package dpp.repository.service;
import dppsdk.core.lifecycle.DppLifecycleEventRecord;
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
import dpp.repo.payloads.DppRepresentation;
import dpp.repo.payloads.DppStatusCode;
import dpp.repo.payloads.ReadDppIdsRequest;
import dpp.repo.payloads.ReadDppIdsResponse;
import dppsdk.core.model.DigitalProductPassport;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;

/** Package-private repository query mechanics. Callers remain responsible for authorization and mode checks. */
public final class DppQueryOperations {
    private final DppRepoBackend backend;
    private final DppPayloadConverter payloadConverter;
    private final DppElementPathService elementPathService;
    private final boolean eventsEnabled;

    DppQueryOperations(DppRepoBackend backend, DppPayloadConverter payloadConverter,
            DppElementPathService elementPathService, boolean eventsEnabled) {
        this.backend = backend;
        this.payloadConverter = payloadConverter;
        this.elementPathService = elementPathService;
        this.eventsEnabled = eventsEnabled;
    }

    Optional<CurrentDppSnapshot> findCurrentSnapshotByDppId(String dppId) {
        return backend.findCurrentSnapshotByDppId(dppId);
    }

    Optional<DigitalProductPassport> findCurrentByDppId(String dppId) {
        return backend.findCurrentByDppId(dppId);
    }

    boolean hasAnyDpp(String dppId) {
        return backend.existsAnyByDppId(dppId);
    }

    JsonNode readById(String dppId, DppRepresentation representation) {
        DigitalProductPassport dpp = backend.findCurrentByDppId(dppId)
                .orElseThrow(() -> notFound("No DPP found for id " + dppId));
        return payloadConverter.represent(dpp, representation);
    }

    JsonNode readByProductId(String productId, DppRepresentation representation) {
        DigitalProductPassport dpp = backend.findCurrentByProductId(productId)
                .orElseThrow(() -> new RepoApiException(DppStatusCode.ClientErrorResourceNotFound,
                        "PRODUCT_NOT_FOUND", "No active DPP found for product id " + productId));
        return payloadConverter.represent(dpp, representation);
    }

    JsonNode readDataElement(String dppId, String elementIdPath, DppRepresentation representation) {
        DigitalProductPassport dpp = backend.findCurrentByDppId(dppId)
                .orElseThrow(() -> notFound("No DPP found for id " + dppId));
        JsonNode element = elementPathService.read(payloadConverter.toJsonNode(dpp), elementIdPath);
        payloadConverter.requireDataElement(element);
        return payloadConverter.representElement(element, representation);
    }

    JsonNode readVersionByDppIdAndDate(String dppId, String timestamp, DppRepresentation representation) {
        Instant requestedAt;
        try {
            requestedAt = Instant.parse(timestamp);
        } catch (DateTimeParseException exception) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "INVALID_DATE",
                    "Invalid UTC timestamp " + timestamp);
        }
        DigitalProductPassport version = backend.findByDppIdAt(dppId, requestedAt)
                .orElseThrow(() -> new RepoApiException(DppStatusCode.ClientErrorResourceNotFound,
                        "DPP_VERSION_NOT_FOUND",
                        "No DPP version found for id " + dppId + " at " + timestamp));
        return payloadConverter.represent(version, representation);
    }

    ReadDppIdsResponse readIdsByProductIds(ReadDppIdsRequest request) {
        PageRequest page = validatedPage(request);
        DppIdPage result = backend.findActiveDppIdsByProductIds(request.getProductIdentifiers(), page.offset(), page.limit());
        ReadDppIdsResponse response = new ReadDppIdsResponse();
        response.setDppIdentifiers(result.dppIds());
        response.setNextCursor(result.nextCursor());
        return response;
    }

    record PageRequest(int offset, int limit) {
    }

    /** Validates a batch lookup request; every caller pages through this so malformed input never reaches a query. */
    static PageRequest validatedPage(ReadDppIdsRequest request) {
        if (request == null || request.getProductIdentifiers() == null || request.getProductIdentifiers().isEmpty()) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "EMPTY_PRODUCT_IDENTIFIERS",
                    "productIdentifiers must not be empty");
        }
        int limit = request.getLimit() == null ? 50 : request.getLimit();
        if (limit <= 0) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "INVALID_LIMIT",
                    "limit must be greater than zero");
        }
        int offset = parseCursor(request.getCursor());
        if (offset > request.getProductIdentifiers().size()) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "INVALID_CURSOR",
                    "cursor is outside the supplied productIdentifiers range");
        }
        return new PageRequest(offset, limit);
    }

    List<String> readAllActiveDppIds() {
        return backend.findAllActiveDppIds();
    }

    List<DppLifecycleEventRecord> readEvents(String dppId) {
        if (!eventsEnabled) {
            throw new RepoApiException(DppStatusCode.ServerNotImplemented, "EVENTS_DISABLED",
                    "Repository lifecycle events are disabled by configuration");
        }
        if (!backend.existsAnyByDppId(dppId)) {
            throw notFound("No DPP found for id " + dppId);
        }
        return backend.findEventsByDppId(dppId);
    }

    private static int parseCursor(String cursor) {
        if (cursor == null) return 0;
        if (cursor.isBlank()) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "INVALID_CURSOR",
                    "cursor must not be blank");
        }
        try {
            int parsed = Integer.parseInt(cursor);
            if (parsed < 0) throw new NumberFormatException("negative");
            return parsed;
        } catch (NumberFormatException exception) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "INVALID_CURSOR",
                    "cursor must be a non-negative integer");
        }
    }

    private static RepoApiException notFound(String message) {
        return new RepoApiException(DppStatusCode.ClientErrorResourceNotFound, "DPP_NOT_FOUND", message);
    }
}
