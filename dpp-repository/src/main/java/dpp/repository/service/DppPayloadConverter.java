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
import com.fasterxml.jackson.databind.ObjectMapper;
import dpp.repo.payloads.DppRepresentation;
import dpp.repo.payloads.DppStatusCode;
import dpp.repository.profile.RepositoryProfiles;
import dppsdk.core.model.DataElement;
import dppsdk.auth.FieldAccess;
import dppsdk.core.model.DigitalProductPassport;
import dppsdk.core.semantic.SemanticPath;
import dppsdk.core.semantic.SemanticResolver;
import dppsdk.core.transport.json.CompressedExpansionResult;
import dppsdk.core.transport.json.CompressedElementExpansionResult;
import dppsdk.core.transport.json.DppJsonCodec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;
import java.util.Set;

/** Handles repository-boundary JSON parsing, profile validation and FULL/COMPRESSED conversion. */
@Component
public final class DppPayloadConverter {
    private static final Logger log = LoggerFactory.getLogger(DppPayloadConverter.class);

    private final DppJsonCodec codec;
    private final RepositoryProfiles profiles;
    private final ObjectMapper objectMapper;

    DppPayloadConverter(DppJsonCodec codec, RepositoryProfiles profiles, ObjectMapper objectMapper) {
        this.codec = codec;
        this.profiles = profiles;
        this.objectMapper = objectMapper;
    }

    DigitalProductPassport parse(String json, DppRepresentation representation) {
        return parse(json, representation, null);
    }

    DigitalProductPassport parse(String json, DppRepresentation representation,
            DigitalProductPassport previous) {
        DigitalProductPassport passport = representation == DppRepresentation.COMPRESSED
                ? expandedCompressed(json, previous) : codec.fromExpandedJson(json);
        profiles.validate(passport);
        return passport;
    }

    JsonNode represent(DigitalProductPassport passport, DppRepresentation representation) {
        if (representation == DppRepresentation.COMPRESSED) {
            return readTree(codec.toCompressedJson(passport));
        }
        return toJsonNode(passport);
    }

    /** Represents only the header and the elements covered by {@code paths}; see {@link FieldAccess}. */
    JsonNode representFiltered(DigitalProductPassport passport, DppRepresentation representation, Set<String> paths) {
        if (paths.contains(FieldAccess.ALL)) return represent(passport, representation);
        JsonNode filtered = FieldAccess.retain(toJsonNode(passport), paths);
        if (representation == DppRepresentation.FULL) return filtered;
        // Partial passports are expected here, so they are decoded without profile validation.
        return represent(codec.fromExpandedJson(writeTree(filtered)), representation);
    }

    JsonNode representElement(JsonNode expanded, DppRepresentation representation) {
        if (representation == DppRepresentation.FULL) return expanded;
        return readTree(codec.toCompressedElementJson(codec.fromExpandedElementJson(writeTree(expanded))));
    }

    JsonNode toJsonNode(DigitalProductPassport passport) {
        return readTree(codec.toExpandedJson(passport));
    }

    DataElement parseDataElement(String expandedJson) {
        return codec.fromExpandedElementJson(expandedJson);
    }

    JsonNode expandCompressedElement(String elementId, String json, DataElement previous,
            List<String> contentSpecificationIds, SemanticPath semanticPath) {
        SemanticResolver resolver = profiles.semanticResolver();
        CompressedElementExpansionResult expansion = resolver == null
                ? codec.expandCompressedElementJsonWithIssues(elementId, json, previous)
                : codec.expandCompressedElementJsonWithIssues(elementId, json, previous,
                        contentSpecificationIds, resolver, semanticPath);
        logExpansionIssues(expansion.issues());
        return readTree(codec.toExpandedElementJson(expansion.element()));
    }

    boolean containsExpandedDataElementMetadata(JsonNode node) {
        if (node == null || node.isNull() || node.isValueNode()) return false;
        if (node.isObject()) {
            if (node.has("elementId") || node.has("objectType")) return true;
            var fields = node.fields();
            while (fields.hasNext()) {
                if (containsExpandedDataElementMetadata(fields.next().getValue())) return true;
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                if (containsExpandedDataElementMetadata(child)) return true;
            }
        }
        return false;
    }

    void requireDataElement(JsonNode value) {
        codec.fromExpandedElementJson(writeTree(value));
    }

    JsonNode readTree(String json) {
        try {
            return objectMapper.readTree(json);
        } catch (IOException exception) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "MALFORMED_JSON",
                    "Malformed JSON payload");
        }
    }

    String writeTree(JsonNode jsonNode) {
        try {
            return objectMapper.writeValueAsString(jsonNode);
        } catch (IOException exception) {
            throw new RepoApiException(DppStatusCode.ServerInternalError, "JSON_SERIALIZATION_FAILED",
                    "Failed to serialize DPP JSON");
        }
    }

    boolean sameCanonicalContent(DigitalProductPassport left, DigitalProductPassport right) {
        return sameJsonValue(toJsonNode(left), toJsonNode(right));
    }

    boolean sameJsonValue(JsonNode left, JsonNode right) {
        if (left.isNumber() && right.isNumber()) {
            return left.decimalValue().compareTo(right.decimalValue()) == 0;
        }
        if (left.isObject() && right.isObject()) {
            if (left.size() != right.size()) return false;
            var fields = left.fields();
            while (fields.hasNext()) {
                var field = fields.next();
                if (!right.has(field.getKey()) || !sameJsonValue(field.getValue(), right.get(field.getKey()))) {
                    return false;
                }
            }
            return true;
        }
        if (left.isArray() && right.isArray()) {
            if (left.size() != right.size()) return false;
            for (int index = 0; index < left.size(); index++) {
                if (!sameJsonValue(left.get(index), right.get(index))) return false;
            }
            return true;
        }
        return left.equals(right);
    }

    private DigitalProductPassport expandedCompressed(String json, DigitalProductPassport previous) {
        JsonNode input = readTree(json);
        if (input != null && input.path("elements").isArray()) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "INVALID_REPRESENTATION",
                    "Expanded DPP JSON requires representation=full");
        }
        SemanticResolver resolver = profiles.semanticResolver();
        CompressedExpansionResult expansion = resolver == null
                ? codec.expandCompressedJson(json, previous)
                : codec.expandCompressedJson(json, previous, resolver);
        logExpansionIssues(expansion.issues());
        return expansion.passport();
    }

    private void logExpansionIssues(List<CompressedExpansionResult.ExpansionIssue> issues) {
        for (CompressedExpansionResult.ExpansionIssue issue : issues) {
            log.info("Compressed DPP expansion at {}: {}", issue.path(), issue.reason());
        }
    }
}
