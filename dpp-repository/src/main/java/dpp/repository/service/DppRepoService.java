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

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import dpp.repo.payloads.CreateDppResponse;
import dpp.repo.payloads.DppStatusCode;
import dpp.repo.payloads.ReadDppIdsRequest;
import dpp.repo.payloads.ReadDppIdsResponse;
import dpp.repo.payloads.DppRepresentation;
import dppsdk.core.model.DigitalProductPassport;
import dpp.repository.profile.RepositoryProfiles;
import dppsdk.auth.AccessGrant;
import dppsdk.auth.AuthorizationEvaluator;
import dppsdk.auth.AuthorizationPolicy;
import dppsdk.auth.AuthorizationResource;
import dppsdk.auth.FieldAccess;
import dppsdk.auth.PublicDisclosureProjector;
import dppsdk.auth.SemanticProfileContext;
import dppsdk.auth.TrustedAuthorizationContext;

/**
 * Coordinates the demo repository lifecycle behavior.
 *
 * <p>This service is the module boundary between HTTP-facing controllers and in-memory storage. It
 * delegates full DPP parsing and validation to the SDK adapter layer, records version snapshots and
 * basic lifecycle events, and keeps update/delete semantics consistent for the demo API.</p>
 */
@Service
public class DppRepoService {

    private final DppRepoBackend backend;
    private final DppQueryOperations queryOperations;
    private final DppMutationOperations mutationOperations;
    private final RepositoryProfiles profiles;
    private final DppPayloadConverter payloadConverter;
    private final DppIdentifierExtractor identifierExtractor;
    private final DppElementPathService elementPathService;
    private final Clock clock;
    private final SemanticProfileContext accessProfile;
    private final AuthorizationEvaluator accessEvaluator = new AuthorizationEvaluator();
    private final AuthorizationPolicy accessPolicy;
    private final TrustedPrincipalMapper principalMapper;
    private final PublicDisclosureProjector disclosureProjector;
    @Value("${dpp.repo.security.mode:secured}")
    private String securityMode = "secured";

    @Autowired
    public DppRepoService(
            DppRepoBackend backend,
            RepositoryProfiles profiles,
            @org.springframework.beans.factory.annotation.Value("${dpp.repo.events.enabled:true}") boolean eventsEnabled,
            DppPayloadConverter payloadConverter,
            DppIdentifierExtractor identifierExtractor,
            DppMergePatchService mergePatchService,
            DppElementPathService elementPathService,
            Clock clock,
            AuthorizationPolicy accessPolicy,
            ObjectProvider<TrustedPrincipalMapper> principalMappers,
            ObjectMapper objectMapper
    ) {
        this.backend = backend;
        this.queryOperations = new DppQueryOperations(backend, payloadConverter, elementPathService, eventsEnabled);
        this.mutationOperations = new DppMutationOperations(backend, payloadConverter, identifierExtractor,
                mergePatchService, elementPathService);
        this.profiles = profiles;
        this.payloadConverter = payloadConverter;
        this.identifierExtractor = identifierExtractor;
        this.elementPathService = elementPathService;
        this.clock = clock;
        this.accessPolicy = accessPolicy;
        this.principalMapper = principalMappers == null ? null : principalMappers.getIfAvailable();
        this.disclosureProjector = new PublicDisclosureProjector(objectMapper);
        this.accessProfile = profiles.semanticProfileContext();
    }

    DppRepoService(DppRepoBackend backend, RepositoryProfiles profiles, boolean eventsEnabled,
            DppPayloadConverter payloadConverter, DppIdentifierExtractor identifierExtractor,
            DppMergePatchService mergePatchService, DppElementPathService elementPathService, Clock clock) {
        this(backend, profiles, eventsEnabled, payloadConverter, identifierExtractor, mergePatchService,
                elementPathService, clock, null, null, new ObjectMapper());
    }

    public CreateDppResponse create(String jsonPayload) {
        requireDemoOpen();
        return mutationOperations.create(jsonPayload, DppRepresentation.FULL, Instant.now(clock));
    }

    public CreateDppResponse create(String jsonPayload, DppRepresentation representation) {
        requireDemoOpen();
        return mutationOperations.create(jsonPayload, representation, Instant.now(clock));
    }

    public CreateDppResponse createRequest(String jsonPayload, DppRepresentation representation, Jwt jwt) {
        if (!requiredSecurity()) return create(jsonPayload, representation);
        TrustedAuthorizationContext actor = actor(jwt);
        if (!accessEvaluator.mayCreate(actor, accessPolicy)) throw forbidden("Creating DPPs is not permitted");
        DigitalProductPassport dpp = payloadConverter.parse(jsonPayload, representation);
        AccessGrant grant = grant(actor, dpp);
        if (grant.ownerWrite().isEmpty() || !FieldAccess.covers(payloadConverter.toJsonNode(dpp), grant.ownerWrite()))
            throw forbidden("Creating this DPP requires an owning role whose write grant covers every element");
        return mutationOperations.create(dpp, Instant.now(clock));
    }

    public CreateDppResponse createAt(DigitalProductPassport dpp, Instant occurredAt) {
        requireDemoOpen();
        profiles.validate(dpp);
        return mutationOperations.create(dpp, occurredAt);
    }

    public JsonNode readById(String dppId) {
        return readById(dppId, DppRepresentation.FULL);
    }

    public JsonNode readById(String dppId, DppRepresentation representation) {
        requireDemoOpen();
        return queryOperations.readById(dppId, representation);
    }

    public JsonNode readByIdRequest(String dppId, DppRepresentation representation, Jwt jwt,
            boolean authorizationHeaderPresent) {
        if (!requiredSecurity()) return readById(dppId, representation);
        if (jwt == null) {
            if (authorizationHeaderPresent) throw unauthorized();
            return readPublicDisclosure(dppId);
        }
        Access access = readable(jwt, dppId);
        return payloadConverter.representFiltered(access.dpp(), representation, access.grant().read());
    }

    public JsonNode readPublicDisclosure(String dppId) {
        DigitalProductPassport dpp = queryOperations.findCurrentByDppId(dppId)
                .orElseThrow(() -> notFound("No DPP found"));
        return disclosureProjector.project(dpp, accessPolicy, accessProfile);
    }

    public boolean hasAnyDpp(String dppId) {
        requireDemoOpen();
        return queryOperations.hasAnyDpp(dppId);
    }

    public JsonNode readByProductId(String productId) {
        return readByProductId(productId, DppRepresentation.FULL);
    }

    public JsonNode readByProductId(String productId, DppRepresentation representation) {
        requireDemoOpen();
        return queryOperations.readByProductId(productId, representation);
    }

    public JsonNode readByProductIdRequest(String productId, DppRepresentation representation, Jwt jwt) {
        if (!requiredSecurity()) return readByProductId(productId, representation);
        TrustedAuthorizationContext actor = actor(jwt);
        DigitalProductPassport dpp = backend.findCurrentByProductId(productId)
                .orElseThrow(() -> notFound("No DPP found"));
        AccessGrant grant = grant(actor, dpp);
        if (!grant.canRead()) throw notFound("No DPP found");
        return payloadConverter.representFiltered(dpp, representation, grant.read());
    }

    public JsonNode readVersionByDppIdAndDate(String dppId, String timestamp) {
        return readVersionByDppIdAndDate(dppId, timestamp, DppRepresentation.FULL);
    }

    public JsonNode readVersionByDppIdAndDate(String dppId, String timestamp, DppRepresentation representation) {
        requireDemoOpen();
        return queryOperations.readVersionByDppIdAndDate(dppId, timestamp, representation);
    }

    public JsonNode readVersionByDppIdAndDateRequest(String dppId, String timestamp,
            DppRepresentation representation, Jwt jwt) {
        if (!requiredSecurity()) return readVersionByDppIdAndDate(dppId, timestamp, representation);
        Access access = readable(jwt, dppId);
        DigitalProductPassport historical = backend.findByDppIdAt(dppId, parseTimestamp(timestamp))
                .orElseThrow(() -> new RepoApiException(DppStatusCode.ClientErrorResourceNotFound,
                        "DPP_VERSION_NOT_FOUND", "No DPP version found for id " + dppId + " at " + timestamp));
        AccessGrant grant = grant(access.actor(), historical);
        if (!grant.canRead()) throw notFound("No DPP found");
        return payloadConverter.representFiltered(historical, representation, grant.read());
    }

    public ReadDppIdsResponse readIdsByProductIds(ReadDppIdsRequest request) {
        requireDemoOpen();
        return queryOperations.readIdsByProductIds(request);
    }

    public ReadDppIdsResponse readIdsByProductIdsRequest(ReadDppIdsRequest request, Jwt jwt) {
        if (!requiredSecurity()) return readIdsByProductIds(request);
        Set<String> organizations = lookupOrganizations(jwt);
        DppQueryOperations.PageRequest page = DppQueryOperations.validatedPage(request);
        List<String> identifiers = request.getProductIdentifiers();
        int end = (int) Math.min(identifiers.size(), (long) page.offset() + page.limit());
        List<String> window = identifiers.subList(page.offset(), end);
        // ponytail: one query per organization; add a multi-organization backend query if actors act for many.
        List<String> allowedIds = organizations.stream()
                .flatMap(organization -> backend.findActiveDppIdsByProductIds(window, organization).stream())
                .distinct().toList();
        ReadDppIdsResponse response = new ReadDppIdsResponse();
        response.setDppIdentifiers(allowedIds);
        response.setNextCursor(end < identifiers.size() ? Integer.toString(end) : null);
        return response;
    }

    public List<String> readAllActiveDppIds() {
        requireDemoOpen();
        return queryOperations.readAllActiveDppIds();
    }

    public List<String> readAllActiveDppIdsRequest(Jwt jwt) {
        if (!requiredSecurity()) return readAllActiveDppIds();
        return lookupOrganizations(jwt).stream()
                .flatMap(organization -> backend.findAllActiveDppIds(organization).stream()).toList();
    }

    public JsonNode updateById(String dppId, String patchJson) {
        return updateById(dppId, patchJson, DppRepresentation.FULL);
    }

    public JsonNode updateById(String dppId, String patchJson, DppRepresentation representation) {
        requireDemoOpen();
        return mutationOperations.updateById(dppId, patchJson, representation, Instant.now(clock));
    }

    public JsonNode updateByIdRequest(String dppId, String patchJson,
            DppRepresentation representation, Jwt jwt) {
        if (!requiredSecurity()) return updateById(dppId, patchJson, representation);
        Access access = readable(jwt, dppId);
        if (access.grant().write().isEmpty()) throw forbidden("Updating this DPP is not permitted");
        DigitalProductPassport updated = mutationOperations.updateById(access.snapshot(), dppId, patchJson,
                representation, Instant.now(clock), access.grant().write());
        return payloadConverter.representFiltered(updated, representation, access.grant().read());
    }

    public void deleteById(String dppId) {
        requireDemoOpen();
        mutationOperations.deleteById(dppId, Instant.now(clock));
    }

    public void deleteByIdRequest(String dppId, Jwt jwt) {
        if (!requiredSecurity()) {
            deleteById(dppId);
            return;
        }
        Access access = readable(jwt, dppId);
        if (!access.grant().canDelete()) throw forbidden("Deleting this DPP is not permitted");
        mutationOperations.deleteById(access.snapshot(), dppId, Instant.now(clock));
    }

    public JsonNode readDataElement(String dppId, String elementIdPath) {
        return readDataElement(dppId, elementIdPath, DppRepresentation.FULL);
    }

    public JsonNode readDataElement(String dppId, String elementIdPath, DppRepresentation representation) {
        requireDemoOpen();
        return queryOperations.readDataElement(dppId, elementIdPath, representation);
    }

    public JsonNode readDataElementRequest(String dppId, String elementIdPath,
            DppRepresentation representation, Jwt jwt) {
        if (!requiredSecurity()) return readDataElement(dppId, elementIdPath, representation);
        Access access = readable(jwt, dppId);
        JsonNode element = elementPathService.read(
                FieldAccess.retain(payloadConverter.toJsonNode(access.dpp()), access.grant().read()), elementIdPath);
        payloadConverter.requireDataElement(element);
        return payloadConverter.representElement(element, representation);
    }

    public JsonNode updateDataElement(String dppId, String elementIdPath, JsonNode dataElement) {
        return updateDataElement(dppId, elementIdPath, dataElement, DppRepresentation.FULL);
    }

    JsonNode updateDataElement(String dppId, String elementIdPath, JsonNode dataElement,
            DppRepresentation representation) {
        requireDemoOpen();
        validateElementUpdate(dataElement, representation);
        CurrentDppSnapshot snapshot = backend.findCurrentSnapshotByDppId(dppId)
                .orElseThrow(() -> notFound("No DPP found for id " + dppId));
        return mutationOperations.updateDataElement(snapshot, dppId, elementIdPath, dataElement,
                representation, null, Instant.now(clock));
    }

    public JsonNode updateDataElementRequest(String dppId, String elementIdPath, JsonNode dataElement,
            DppRepresentation representation, Jwt jwt) {
        if (!requiredSecurity()) return updateDataElement(dppId, elementIdPath, dataElement, representation);
        validateElementUpdate(dataElement, representation);
        Access access = readable(jwt, dppId);
        if (access.grant().write().isEmpty()) throw forbidden("Updating this DPP is not permitted");
        String selector = elementIdPath;
        if (!access.grant().read().contains(FieldAccess.ALL)) {
            // Selectors address the caller's filtered view; translate to the stored position by elementId.
            JsonNode canonical = payloadConverter.toJsonNode(access.dpp());
            JsonNode visibleTree = FieldAccess.retain(canonical, access.grant().read());
            JsonNode visible = elementPathService.read(visibleTree, elementIdPath);
            payloadConverter.requireDataElement(visible);
            selector = canonicalSelector(canonical, elementPathService.semanticPath(visibleTree, elementIdPath).segments());
            if (!visible.equals(elementPathService.read(canonical, selector)))
                throw forbidden("Only data elements the caller can read completely may be updated");
        }
        return mutationOperations.updateDataElement(access.snapshot(), dppId, selector, dataElement,
                representation, access.grant().write(), Instant.now(clock));
    }

    private String canonicalSelector(JsonNode canonical, List<String> elementIds) {
        StringBuilder selector = new StringBuilder("$");
        JsonNode elements = canonical.path("elements");
        for (String elementId : elementIds) {
            int match = -1;
            for (int index = 0; index < elements.size(); index++) {
                if (!elementId.equals(elements.get(index).path("elementId").asText(null))) continue;
                if (match >= 0) throw forbidden("The selected data element is ambiguous");
                match = index;
            }
            if (match < 0) throw notFound("No DPP found");
            selector.append(".elements[").append(match).append(']');
            elements = elements.get(match).path("elements");
        }
        return selector.toString();
    }

    private void validateElementUpdate(JsonNode dataElement, DppRepresentation representation) {
        if (dataElement == null || (representation == DppRepresentation.FULL && !dataElement.isObject())) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "INVALID_ELEMENT_UPDATE",
                    "UpdateDataElement payload is invalid for the selected representation");
        }
        if (representation == DppRepresentation.COMPRESSED
                && payloadConverter.containsExpandedDataElementMetadata(dataElement)) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "INVALID_ELEMENT_UPDATE",
                    "Compressed updates must omit expanded DataElement metadata");
        }
    }

    public List<DppLifecycleEventRecord> readEvents(String dppId) {
        requireDemoOpen();
        return queryOperations.readEvents(dppId);
    }

    public List<DppLifecycleEventRecord> readEventsRequest(String dppId, Jwt jwt) {
        if (!requiredSecurity()) return readEvents(dppId);
        Access access = readable(jwt, dppId);
        if (!access.grant().canReadEvents()) throw forbidden("Reading lifecycle events of this DPP is not permitted");
        return queryOperations.readEvents(dppId);
    }

    /** The caller's view of one current passport. */
    private record Access(TrustedAuthorizationContext actor, CurrentDppSnapshot snapshot, AccessGrant grant) {
        DigitalProductPassport dpp() { return snapshot.dpp(); }
    }

    /** Loads the current passport; one the caller may not read is reported as missing so existence stays hidden. */
    private Access readable(Jwt jwt, String dppId) {
        TrustedAuthorizationContext actor = actor(jwt);
        CurrentDppSnapshot snapshot = queryOperations.findCurrentSnapshotByDppId(dppId)
                .orElseThrow(() -> notFound("No DPP found"));
        AccessGrant grant = grant(actor, snapshot.dpp());
        if (!grant.canRead()) throw notFound("No DPP found");
        return new Access(actor, snapshot, grant);
    }

    private AccessGrant grant(TrustedAuthorizationContext actor, DigitalProductPassport dpp) {
        AccessGrant grant = accessEvaluator.evaluate(actor, resource(dpp), accessPolicy);
        return accessProfile.supports(dpp.getDppHeader().getContentSpecificationIds()) ? grant : grant.wholeDocumentOnly();
    }

    private Set<String> lookupOrganizations(Jwt jwt) {
        Set<String> organizations = accessEvaluator.lookupOrganizations(actor(jwt), accessPolicy);
        if (organizations.isEmpty()) throw forbidden("Listing DPPs requires an owning role with read access");
        return organizations;
    }

    private static AuthorizationResource resource(DigitalProductPassport dpp) {
        return new AuthorizationResource(dpp.getDppHeader().getDigitalProductPassportId(),
                dpp.getDppHeader().getEconomicOperatorId());
    }

    private static Instant parseTimestamp(String timestamp) {
        try {
            return Instant.parse(timestamp);
        } catch (java.time.format.DateTimeParseException exception) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "INVALID_DATE",
                    "Invalid UTC timestamp " + timestamp);
        }
    }

    private RepoApiException notFound(String message) {
        return new RepoApiException(DppStatusCode.ClientErrorResourceNotFound, "DPP_NOT_FOUND", message);
    }

    private RepoApiException forbidden(String message) {
        return new RepoApiException(DppStatusCode.ClientForbidden, "ACCESS_DENIED", message);
    }

    private boolean requiredSecurity() { return !"demo-open".equals(securityMode); }

    /** Maps the verified token of the current request; the passed JWT must be that exact authenticated instance. */
    private TrustedAuthorizationContext actor(Jwt jwt) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (jwt == null || principalMapper == null || !(authentication instanceof JwtAuthenticationToken verified)
                || !verified.isAuthenticated()
                || (jwt != verified.getToken() && jwt != verified.getPrincipal())) {
            throw unauthorized();
        }
        TrustedAuthorizationContext actor = principalMapper.map(verified.getToken());
        if (actor == null) throw forbidden("The access token carries no EN 18239 actor role");
        return actor;
    }

    private void requireDemoOpen() { if (!"demo-open".equals(securityMode)) throw unauthorized(); }
    private RepoApiException unauthorized() {
        return new RepoApiException(DppStatusCode.ClientNotAuthorized, "AUTHENTICATION_REQUIRED",
                "Authentication is required for this repository operation");
    }

}
