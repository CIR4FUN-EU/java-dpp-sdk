package dpp.repository.service;
import dpp.repository.api.response.*;
import dpp.repository.api.error.*;
import dpp.repository.api.tracing.*;
import dpp.repository.api.openapi.*;
import dpp.repository.service.*;
import dpp.repository.repository.*;
import dpp.repository.repository.impl.memory.*;
import dpp.repository.repository.impl.postgres.*;
import dpp.repository.profile.*;
import dpp.repository.security.*;
import dpp.repository.config.*;
import dpp.repository.bootstrap.*;
import dpp.repository.error.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dpp.repo.payloads.CreateDppResponse;
import dpp.repo.payloads.DppRepresentation;
import dpp.repo.payloads.DppStatusCode;
import dppsdk.auth.AccessDeniedException;
import dppsdk.auth.FieldAccess;
import dppsdk.core.model.DigitalProductPassport;

import java.time.Instant;
import java.util.Map;
import java.util.Set;

/** Package-private persistence and DPP mutation mechanics; callers enforce route and access policy. */
public final class DppMutationOperations {
    private final DppRepoBackend backend;
    private final DppPayloadConverter payloadConverter;
    private final DppIdentifierExtractor identifierExtractor;
    private final DppMergePatchService mergePatchService;
    private final DppElementPathService elementPathService;

    DppMutationOperations(DppRepoBackend backend, DppPayloadConverter payloadConverter,
            DppIdentifierExtractor identifierExtractor, DppMergePatchService mergePatchService,
            DppElementPathService elementPathService) {
        this.backend = backend;
        this.payloadConverter = payloadConverter;
        this.identifierExtractor = identifierExtractor;
        this.mergePatchService = mergePatchService;
        this.elementPathService = elementPathService;
    }

    CreateDppResponse create(String jsonPayload, DppRepresentation representation, Instant occurredAt) {
        return create(payloadConverter.parse(jsonPayload, representation), occurredAt);
    }

    CreateDppResponse create(DigitalProductPassport dpp, Instant occurredAt) {
        String dppId = identifierExtractor.extractDppId(dpp);
        backend.create(dpp, occurredAt);
        return new CreateDppResponse(dppId);
    }

    JsonNode updateById(String dppId, String patchJson, DppRepresentation representation, Instant occurredAt) {
        CurrentDppSnapshot snapshot = backend.findCurrentSnapshotByDppId(dppId)
                .orElseThrow(() -> notFound("No DPP found for id " + dppId));
        return payloadConverter.represent(
                updateById(snapshot, dppId, patchJson, representation, occurredAt, null), representation);
    }

    /** Applies a merge patch; {@code writePaths} limits the changed fields, {@code null} leaves them unrestricted. */
    DigitalProductPassport updateById(CurrentDppSnapshot snapshot, String dppId, String patchJson,
            DppRepresentation representation, Instant occurredAt, Set<String> writePaths) {
        DigitalProductPassport current = snapshot.dpp();
        JsonNode currentJson = payloadConverter.represent(current, representation);
        JsonNode merged = mergePatchService.merge(currentJson.deepCopy(), payloadConverter.readTree(patchJson));
        DigitalProductPassport mergedDpp = payloadConverter.parse(payloadConverter.writeTree(merged),
                representation, current);
        String mergedDppId = identifierExtractor.extractDppId(mergedDpp);
        if (!dppId.equals(mergedDppId)) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "DPP_ID_IMMUTABLE",
                    "The DPP id in the patch result must remain " + dppId);
        }
        String mergedProductId = identifierExtractor.extractProductId(mergedDpp);
        if (!identifierExtractor.extractProductId(current).equals(mergedProductId)) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "PRODUCT_ID_IMMUTABLE",
                    "The product id in the patch result must remain " + identifierExtractor.extractProductId(current));
        }
        if (writePaths != null && !current.getDppHeader().getEconomicOperatorId()
                .equals(mergedDpp.getDppHeader().getEconomicOperatorId())) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "ORGANIZATION_IMMUTABLE",
                    "The economic operator in the DPP header cannot be changed");
        }
        if (payloadConverter.sameCanonicalContent(current, mergedDpp)) return mergedDpp;
        requireChangesWithin(payloadConverter.toJsonNode(current), payloadConverter.toJsonNode(mergedDpp), writePaths);
        backend.appendVersion(mergedDpp, snapshot.versionNo(), occurredAt, "DPP_UPDATED",
                Map.of("productId", mergedProductId));
        return mergedDpp;
    }

    void deleteById(String dppId, Instant occurredAt) {
        CurrentDppSnapshot snapshot = backend.findCurrentSnapshotByDppId(dppId)
                .orElseThrow(() -> notFound("No DPP found for id " + dppId));
        deleteById(snapshot, dppId, occurredAt);
    }

    void deleteById(CurrentDppSnapshot snapshot, String dppId, Instant occurredAt) {
        backend.softDelete(dppId, snapshot.versionNo(), occurredAt);
    }

    JsonNode updateDataElement(CurrentDppSnapshot snapshot, String dppId, String elementIdPath, JsonNode dataElement,
            DppRepresentation representation, Set<String> writePaths, Instant occurredAt) {
        DigitalProductPassport current = snapshot.dpp();
        ObjectNode currentTree = (ObjectNode) payloadConverter.toJsonNode(current);
        ObjectNode workingTree = currentTree.deepCopy();
        JsonNode currentElement = elementPathService.read(workingTree, elementIdPath);
        payloadConverter.requireDataElement(currentElement);
        JsonNode originalElementId = currentElement.path("elementId").deepCopy();
        JsonNode originalObjectType = currentElement.path("objectType").deepCopy();
        if (representation == DppRepresentation.COMPRESSED) {
            var oldElement = payloadConverter.parseDataElement(payloadConverter.writeTree(currentElement));
            JsonNode incoming = dataElement;
            if (incoming.isObject()) {
                JsonNode currentOperational = payloadConverter.representElement(currentElement,
                        DppRepresentation.COMPRESSED);
                if (currentOperational.isObject()) incoming = mergePatchService.merge(currentOperational.deepCopy(), incoming);
            }
            var semanticPath = elementPathService.semanticPath(workingTree, elementIdPath);
            dataElement = payloadConverter.expandCompressedElement(oldElement.getElementId(),
                    payloadConverter.writeTree(incoming), oldElement,
                    current.getDppHeader().getContentSpecificationIds(), semanticPath);
        }
        JsonNode updatedElement = elementPathService.amend(workingTree, elementIdPath, dataElement);
        if (!originalElementId.equals(updatedElement.path("elementId"))
                || !originalObjectType.equals(updatedElement.path("objectType"))) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "DATA_ELEMENT_IDENTITY_MISMATCH",
                    "The update DataElement must retain the selected elementId and objectType");
        }
        payloadConverter.requireDataElement(updatedElement);
        DigitalProductPassport updatedDpp = payloadConverter.parse(payloadConverter.writeTree(workingTree),
                DppRepresentation.FULL);
        if (!dppId.equals(identifierExtractor.extractDppId(updatedDpp))) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "DPP_ID_IMMUTABLE",
                    "The DPP id must remain unchanged during element updates");
        }
        String currentProductId = identifierExtractor.extractProductId(current);
        if (!currentProductId.equals(identifierExtractor.extractProductId(updatedDpp))) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "PRODUCT_ID_IMMUTABLE",
                    "The product id must remain unchanged during element updates");
        }
        requireChangesWithin(currentTree, workingTree, writePaths);
        if (payloadConverter.sameCanonicalContent(current, updatedDpp))
            return payloadConverter.representElement(updatedElement, representation);
        backend.appendVersion(updatedDpp, snapshot.versionNo(), occurredAt, "DATA_ELEMENT_UPDATED",
                Map.of("elementIdPath", elementIdPath));
        return payloadConverter.representElement(updatedElement, representation);
    }

    private static void requireChangesWithin(JsonNode before, JsonNode after, Set<String> writePaths) {
        if (writePaths == null) return;
        try {
            FieldAccess.requireChangesWithin(before, after, writePaths);
        } catch (AccessDeniedException exception) {
            throw new RepoApiException(DppStatusCode.ClientForbidden, "ACCESS_DENIED",
                    "The update may change only fields covered by the caller's write grant");
        }
    }

    private static RepoApiException notFound(String message) {
        return new RepoApiException(DppStatusCode.ClientErrorResourceNotFound, "DPP_NOT_FOUND", message);
    }
}
