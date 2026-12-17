package demo.repo.security;
import dppsdk.core.lifecycle.DppLifecycleEventType;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;

import dpp.repo.payloads.DppStatusCode;
import dpp.repo.payloads.DppRepresentation;
import dppsdk.auth.SemanticProfileContext;
import dppsdk.core.model.DataElement;
import dppsdk.core.model.DigitalProductPassport;
import dppsdk.core.model.DppHeader;
import dppsdk.core.model.Granularity;
import dppsdk.core.model.SingleValuedDataElement;
import dppsdk.core.transport.json.DppJsonCodec;
import demo.repo.error.RepoApiException;
import demo.repo.profile.RepositoryProfiles;
import demo.repo.repository.DppRepoBackend;
import demo.repo.repository.impl.memory.InMemoryDppStore;
import demo.repo.repository.impl.memory.InMemoryDppStoreTestAccess;
import demo.repo.service.DppRepoService;

@SpringBootTest(properties = {
        "spring.profiles.active=secure-demo",
        "dpp.repo.profile=core",
        "dpp.repo.backend=memory",
        "dpp.repo.events.enabled=true",
        "dpp.repo.security.mode=secured",
        "dpp.repo.security.issuer=http://localhost/realms/core-test",
        "dpp.repo.security.jwk-set-uri=http://localhost/realms/core-test/keys",
        "dpp.repo.security.audience=dpp-repository",
        "dpp.repo.security.local-demo=true",
        "dpp.repo.security.policy=classpath:security/core-required-access-policy.json",
        "dpp.repo.security.swagger.enabled=false",
        "logging.level.root=WARN"
})
@AutoConfigureMockMvc
class CoreSecuredModeSecurityTest {
    private static final String ISSUER = "http://localhost/realms/core-test";
    private static final String CORE_SPECIFICATION = "urn:cir4fun:synthetic:core:1";

    @Autowired MockMvc mockMvc;
    @Autowired RepositoryProfiles profiles;
    @Autowired SemanticProfileContext semanticProfile;
    @Autowired DppRepoBackend backend;
    @Autowired InMemoryDppStore store;
    @Autowired DppRepoService repoService;
    private final DppJsonCodec codec = new DppJsonCodec();

    @BeforeEach
    void clearRepository() {
        InMemoryDppStoreTestAccess.clear(store);
    }

    @Test
    void coreSecuredModeConfigurationStartsWithItsOwnSemanticContext() {
        assertEquals("core", profiles.selected().id());
        assertEquals("core", semanticProfile.profileId());
        assertEquals("1.0.0", semanticProfile.profileVersion());
        assertEquals(List.of(CORE_SPECIFICATION), semanticProfile.supportedContentSpecificationIds());
    }

    @Test
    void coreSecuredModeRejectsEmptyMalformedAndUnsupportedAuthorizationWithoutPublicFallback() throws Exception {
        DigitalProductPassport dpp = passport("core-auth-header", "private-value");
        mockMvc.perform(post("/v1/dpps").param("representation", "full").with(token("dpp-manufacturer"))
                        .contentType("application/json").content(codec.toExpandedJson(dpp)))
                .andExpect(status().isCreated());

        for (String authorization : List.of("", "Bearer", "Malformed value", "Basic dGVzdA==")) {
            mockMvc.perform(get("/v1/dpps/core-auth-header").header("Authorization", authorization))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.payload.data").doesNotExist());
        }
    }

    @Test
    void rootRedirectRemainsUnavailableWhenSwaggerIsDisabled() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.statusCode").value("ClientErrorResourceNotFound"));
    }

    @Test
    void coreFullReadRequiresMappedRoleAndStoredOrganization() throws Exception {
        DigitalProductPassport dpp = passport("core-required-read", "private-value");
        String body = codec.toExpandedJson(dpp);

        mockMvc.perform(post("/v1/dpps").param("representation", "full")
                        .contentType("application/json").content(body))
                .andExpect(status().isUnauthorized());
        assertTrue(backend.findCurrentSnapshotByDppId("core-required-read").isEmpty());
        assertTrue(backend.findEventsByDppId("core-required-read").isEmpty());
        mockMvc.perform(post("/v1/dpps").param("representation", "full")
                        .with(token("dpp-manufacturer")).contentType("application/json").content(body))
                .andExpect(status().isCreated());
        assertEquals(1, backend.findEventsByDppId("core-required-read").size());
        assertEquals(1, InMemoryDppStoreTestAccess.versionsForProduct(store,
                dpp.getDppHeader().getUniqueProductIdentifier()).size());

        mockMvc.perform(get("/v1/dpps/core-required-read").param("representation", "full"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.data.digitalProductPassportId").value("core-required-read"))
                .andExpect(jsonPath("$.payload.data.elements").doesNotExist());
        mockMvc.perform(get("/v1/dpps/core-required-read").param("representation", "full")
                        .with(token("dpp-distributor")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.digitalProductPassportId").value("core-required-read"))
                .andExpect(jsonPath("$.payload.elements[0].value").value("private-value"));
        mockMvc.perform(get("/v1/dpps/core-required-read").param("representation", "compressed")
                        .with(token("dpp-distributor")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/v1/dpps/core-required-read").with(token("foreign-distributor")))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/v1/dpps/core-required-read").with(token("unmapped-client")))
                .andExpect(status().isForbidden());
    }

    @Test
    void coreFieldEditorCanChangeOnlyTheConfiguredLabelAndCannotUseOtherMutations() throws Exception {
        String dppId = "core-required-field-editor";
        DigitalProductPassport dpp = passportWithLabel(dppId, "private-value", "Original label");
        mockMvc.perform(post("/v1/dpps").param("representation", "full").with(token("dpp-manufacturer"))
                        .contentType("application/json").content(codec.toExpandedJson(dpp)))
                .andExpect(status().isCreated());

        var before = backend.findCurrentSnapshotByDppId(dppId).orElseThrow();
        int versionsBefore = InMemoryDppStoreTestAccess.versionsForProduct(store,
                dpp.getDppHeader().getUniqueProductIdentifier()).size();
        int eventsBefore = backend.findEventsByDppId(dppId).size();
        var label = new ObjectMapper().readTree(codec.toExpandedJson(dpp)).path("elements").get(1);
        ((com.fasterxml.jackson.databind.node.ObjectNode) label).put("value", "Field Editor label");
        String path = "/v1/dpps/" + dppId + "/elements/$.elements[1]?representation=full";

        mockMvc.perform(patch(path).with(fieldEditorToken()).contentType("application/json")
                        .content(label.toString()))
                .andExpect(status().isOk());
        var updated = backend.findCurrentSnapshotByDppId(dppId).orElseThrow();
        assertEquals("Field Editor label", ((SingleValuedDataElement) updated.dpp().getDataElements().get(1)).getValue());
        assertEquals("private-value", ((SingleValuedDataElement) updated.dpp().getDataElements().get(0)).getValue());
        assertEquals(before.versionNo() + 1, updated.versionNo());
        assertEquals(versionsBefore + 1, InMemoryDppStoreTestAccess.versionsForProduct(store,
                dpp.getDppHeader().getUniqueProductIdentifier()).size());
        assertEquals(eventsBefore + 1, backend.findEventsByDppId(dppId).size());

        var deniedSecret = new ObjectMapper().readTree(codec.toExpandedJson(dpp)).path("elements").get(0);
        ((com.fasterxml.jackson.databind.node.ObjectNode) deniedSecret).put("value", "not-allowed");
        mockMvc.perform(patch("/v1/dpps/" + dppId + "/elements/$.elements[0]?representation=full")
                        .with(fieldEditorToken()).contentType("application/json").content(deniedSecret.toString()))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/v1/dpps/" + dppId).param("representation", "full")
                        .with(fieldEditorToken()).contentType("application/json").content("{\"dppStatus\":\"inactive\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/v1/dpps/" + dppId).with(fieldEditorToken()))
                .andExpect(status().isForbidden());

        assertEquals(updated, backend.findCurrentSnapshotByDppId(dppId).orElseThrow());
        assertEquals(versionsBefore + 1, InMemoryDppStoreTestAccess.versionsForProduct(store,
                dpp.getDppHeader().getUniqueProductIdentifier()).size());
        assertEquals(eventsBefore + 1, backend.findEventsByDppId(dppId).size());
    }

    @Test
    void corePublicDisclosureContainsOnlyExplicitlyAllowlistedHeaderData() throws Exception {
        DigitalProductPassport dpp = passport("core-required-public", "do-not-disclose-this");
        mockMvc.perform(post("/v1/dpps").param("representation", "full")
                        .with(token("dpp-manufacturer")).contentType("application/json")
                        .content(codec.toExpandedJson(dpp)))
                .andExpect(status().isCreated());

        var result = mockMvc.perform(get("/v1/dpps/core-required-public"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.data.digitalProductPassportId").value("core-required-public"))
                .andExpect(jsonPath("$.payload.data.secret").doesNotExist())
                .andReturn();
        assertTrue(!result.getResponse().getContentAsString().contains("do-not-disclose-this"));
        assertEquals(1, result.getResponse().getContentAsString().split("digitalProductPassportId", -1).length - 1);
    }

    @Test
    void coreDeniedFineGrainedWriteReturnsForbiddenWithoutRevisionOrEvent() throws Exception {
        DigitalProductPassport dpp = passport("core-required-denied-write", "private-value");
        mockMvc.perform(post("/v1/dpps").param("representation", "full")
                        .with(token("dpp-manufacturer")).contentType("application/json")
                        .content(codec.toExpandedJson(dpp)))
                .andExpect(status().isCreated());
        var before = backend.findCurrentSnapshotByDppId("core-required-denied-write").orElseThrow();
        int versionsBefore = InMemoryDppStoreTestAccess.versionsForProduct(store,
                dpp.getDppHeader().getUniqueProductIdentifier()).size();
        int eventsBefore = backend.findEventsByDppId("core-required-denied-write").size();

        mockMvc.perform(patch("/v1/dpps/core-required-denied-write/elements/$.elements[0]")
                        .with(fieldEditorToken())
                        .contentType("application/json")
                        .content("\"changed outside the write grant\""))
                .andExpect(status().isForbidden());

        var after = backend.findCurrentSnapshotByDppId("core-required-denied-write").orElseThrow();
        assertEquals(before, after);
        assertEquals(versionsBefore, InMemoryDppStoreTestAccess.versionsForProduct(store,
                dpp.getDppHeader().getUniqueProductIdentifier()).size());
        assertEquals(eventsBefore, backend.findEventsByDppId("core-required-denied-write").size());
    }

    @Test
    void coreReaderOperationsRequireBothOperationGrantAndFullReadScope() throws Exception {
        DigitalProductPassport dpp = passport("core-required-operations", "private-value");
        String productId = dpp.getDppHeader().getUniqueProductIdentifier();
        mockMvc.perform(post("/v1/dpps").param("representation", "full")
                        .with(token("dpp-manufacturer")).contentType("application/json")
                        .content(codec.toExpandedJson(dpp)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/v1/dpps/core-required-operations/elements/$.elements[0]")
                        .param("representation", "full").with(token("dpp-distributor")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.elementId").value("secret"));
        mockMvc.perform(get("/v1/dppsByProductId/" + productId)
                        .param("representation", "full").with(token("dpp-distributor")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.digitalProductPassportId").value("core-required-operations"));
        mockMvc.perform(post("/v1/dppsByProductIds").with(token("dpp-distributor"))
                        .contentType("application/json")
                        .content("{\"productIdentifiers\":[\"" + productId + "\"],\"limit\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.dppIdentifiers[0]").value("core-required-operations"));
        mockMvc.perform(get("/v1/dppsByIdAndDate/core-required-operations")
                        .param("date", Instant.now().plusSeconds(60).toString())
                        .param("representation", "full").with(token("dpp-distributor")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.digitalProductPassportId").value("core-required-operations"));
        mockMvc.perform(get("/v1/dpps/core-required-operations/elements/$.elements[0]")
                        .with(token("foreign-distributor")))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/v1/dppsByProductId/" + productId)
                        .with(token("unmapped-client")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/v1/dpps/core-required-operations/elements/$.elements[0]"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void listingAndEventsRequireAnOwningReader() throws Exception {
        DigitalProductPassport dpp = passport("core-required-editor-operations", "private-value");
        mockMvc.perform(post("/v1/dpps").param("representation", "full")
                        .with(token("dpp-manufacturer")).contentType("application/json")
                        .content(codec.toExpandedJson(dpp)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/internal/dpps").with(token("dpp-market-surveillance")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/internal/dpps").with(token("dpp-recycler")))
                .andExpect(status().isForbidden());
        assertTrue(mockMvc.perform(get("/internal/dpps").with(token("dpp-distributor")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()
                .contains("core-required-editor-operations"));
        var response = mockMvc.perform(get("/internal/dpps").with(token("dpp-manufacturer")))
                .andExpect(status().isOk()).andReturn();
        assertTrue(response.getResponse().getContentAsString().contains("core-required-editor-operations"));
        mockMvc.perform(get("/internal/dpps/core-required-editor-operations/events")
                        .with(token("dpp-manufacturer")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/internal/dpps/core-required-editor-operations/events")
                        .with(token("dpp-manufacturer")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/internal/dpps/core-required-editor-operations/events")
                        .with(token("dpp-distributor")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/internal/dpps/core-required-editor-operations/events")
                        .with(token("dpp-market-surveillance")))
                .andExpect(status().isForbidden());
    }

    @Test
    void fullUpdateAndDeleteRequireExplicitGrantAndPreserveMutationInvariants() throws Exception {
        DigitalProductPassport dpp = passport("core-required-full-update", "private-value");
        String productId = dpp.getDppHeader().getUniqueProductIdentifier();
        mockMvc.perform(post("/v1/dpps").param("representation", "full").with(token("dpp-manufacturer"))
                        .contentType("application/json").content(codec.toExpandedJson(dpp)))
                .andExpect(status().isCreated());
        var before = backend.findCurrentSnapshotByDppId("core-required-full-update").orElseThrow();
        int versionsBefore = InMemoryDppStoreTestAccess.versionsForProduct(store, productId).size();
        int eventsBefore = backend.findEventsByDppId("core-required-full-update").size();

        mockMvc.perform(patch("/v1/dpps/core-required-full-update").param("representation", "full")
                        .with(token("dpp-distributor")).contentType("application/json")
                        .content("{\"dppStatus\":\"retired\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/v1/dpps/core-required-full-update").with(token("dpp-distributor")))
                .andExpect(status().isForbidden());
        assertEquals(before, backend.findCurrentSnapshotByDppId("core-required-full-update").orElseThrow());
        assertEquals(versionsBefore, InMemoryDppStoreTestAccess.versionsForProduct(store, productId).size());
        assertEquals(eventsBefore, backend.findEventsByDppId("core-required-full-update").size());

        mockMvc.perform(patch("/v1/dpps/core-required-full-update").param("representation", "full")
                        .with(token("dpp-manufacturer")).contentType("application/json")
                        .content("{\"dppStatus\":\"retired\"}"))
                .andExpect(status().isOk());
        var updated = backend.findCurrentSnapshotByDppId("core-required-full-update").orElseThrow();
        assertEquals("retired", updated.dpp().getDppHeader().getDppStatus());
        assertEquals(before.versionNo() + 1, updated.versionNo());
        assertEquals(versionsBefore + 1, InMemoryDppStoreTestAccess.versionsForProduct(store, productId).size());

        mockMvc.perform(patch("/v1/dpps/core-required-full-update").param("representation", "full")
                        .with(token("dpp-manufacturer")).contentType("application/json")
                        .content("{\"economicOperatorId\":\"urn:foreign:operator\"}"))
                .andExpect(status().isBadRequest());
        assertEquals(updated, backend.findCurrentSnapshotByDppId("core-required-full-update").orElseThrow());
        assertEquals(versionsBefore + 1, InMemoryDppStoreTestAccess.versionsForProduct(store, productId).size());

        mockMvc.perform(delete("/v1/dpps/core-required-full-update").with(token("dpp-manufacturer")))
                .andExpect(status().isNoContent());
        assertTrue(backend.findCurrentSnapshotByDppId("core-required-full-update").isEmpty());
        assertTrue(backend.existsAnyByDppId("core-required-full-update"));
        var events = backend.findEventsByDppId("core-required-full-update");
        assertEquals(DppLifecycleEventType.DPP_DELETED, events.get(events.size() - 1).eventType());
    }

    @Test
    void directCreateAtCannotBypassSecuredModeAuthorizationOrPersistState() {
        DigitalProductPassport dpp = passport("core-required-direct-service", "private-value");
        RepoApiException denied = assertThrows(RepoApiException.class,
                () -> repoService.createAt(dpp, Instant.parse("2026-11-23T12:00:00Z")));

        assertEquals(DppStatusCode.ClientNotAuthorized, denied.statusCode());
        assertTrue(backend.findCurrentSnapshotByDppId("core-required-direct-service").isEmpty());
        assertTrue(InMemoryDppStoreTestAccess.versionsForProduct(store, dpp.getDppHeader()
                .getUniqueProductIdentifier()).isEmpty());
        assertTrue(backend.findEventsByDppId("core-required-direct-service").isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"full", "compressed"})
    void wholeUpdateCannotModifyUnapprovedFieldsOrMetadata(String representation) throws Exception {
        String id = "core-required-full-scope";
        DigitalProductPassport dpp = passportWithLabel(id, "private-value", "Original label");
        mockMvc.perform(post("/v1/dpps").param("representation", "full").with(token("dpp-manufacturer"))
                        .contentType("application/json").content(codec.toExpandedJson(dpp)))
                .andExpect(status().isCreated());

        var before = backend.findCurrentSnapshotByDppId(id).orElseThrow();
        var history = InMemoryDppStoreTestAccess.versionsForProduct(store,
                dpp.getDppHeader().getUniqueProductIdentifier());
        var events = backend.findEventsByDppId(id);
        var expanded = (com.fasterxml.jackson.databind.node.ObjectNode)
                new ObjectMapper().readTree(codec.toExpandedJson(dpp));
        ((com.fasterxml.jackson.databind.node.ObjectNode) expanded.path("elements").get(0))
                .put("value", "unauthorized value");
        String privateChange = "full".equals(representation)
                ? expanded.toString() : "{\"secret\":\"unauthorized value\"}";

        for (String body : List.of(privateChange, "{\"lastUpdated\":\"2026-12-01T10:00:00Z\"}")) {
            mockMvc.perform(patch("/v1/dpps/" + id).param("representation", representation)
                            .with(fieldEditorToken()).contentType("application/json").content(body))
                    .andExpect(status().isForbidden());
            assertEquals(before, backend.findCurrentSnapshotByDppId(id).orElseThrow());
            assertEquals(history, InMemoryDppStoreTestAccess.versionsForProduct(store,
                    dpp.getDppHeader().getUniqueProductIdentifier()));
            assertEquals(events, backend.findEventsByDppId(id));
        }

        mockMvc.perform(patch("/v1/dpps/" + id).param("representation", representation)
                        .with(token("dpp-manufacturer")).contentType("application/json")
                        .content("{\"dppStatus\":\"retired\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.dppStatus").value("retired"));
        assertEquals(before.versionNo() + 1, backend.findCurrentSnapshotByDppId(id).orElseThrow().versionNo());

        var authorized = (com.fasterxml.jackson.databind.node.ObjectNode)
                new ObjectMapper().readTree(codec.toExpandedJson(dpp));
        ((com.fasterxml.jackson.databind.node.ObjectNode) authorized.path("elements").get(1))
                .put("value", "Approved whole-document label");
        authorized.put("dppStatus", "retired");
        String labelChange = "full".equals(representation)
                ? authorized.toString() : "{\"label\":\"Approved whole-document label\"}";
        mockMvc.perform(patch("/v1/dpps/" + id).param("representation", representation)
                        .with(fieldEditorToken()).contentType("application/json").content(labelChange))
                .andExpect(status().isOk());
        var updated = backend.findCurrentSnapshotByDppId(id).orElseThrow();
        assertEquals(before.versionNo() + 2, updated.versionNo());
        assertEquals("Approved whole-document label",
                ((SingleValuedDataElement) updated.dpp().getDataElements().get(1)).getValue());
    }

    @Test
    void coreSyntheticLabelGrantDoesNotApplyToOtherContentSpecifications() throws Exception {
        String id = "core-required-other-specification";
        DigitalProductPassport synthetic = passportWithLabel(id, "private-value", "Private label");
        DigitalProductPassport dpp = synthetic.toBuilder().dppHeader(synthetic.getDppHeader().toBuilder()
                .contentSpecificationIds(List.of("urn:example:other:content:specification")).build()).build();
        mockMvc.perform(post("/v1/dpps").param("representation", "full").with(token("dpp-manufacturer"))
                        .contentType("application/json").content(codec.toExpandedJson(dpp)))
                .andExpect(status().isCreated());

        var before = backend.findCurrentSnapshotByDppId(id).orElseThrow();
        var history = InMemoryDppStoreTestAccess.versionsForProduct(store,
                dpp.getDppHeader().getUniqueProductIdentifier());
        var events = backend.findEventsByDppId(id);
        mockMvc.perform(patch("/v1/dpps/" + id + "/elements/$.elements[1]")
                        .param("representation", "compressed").with(fieldEditorToken())
                        .contentType("application/json").content("\"Unauthorized label\""))
                .andExpect(status().isForbidden());
        assertEquals(before, backend.findCurrentSnapshotByDppId(id).orElseThrow());
        assertEquals(history, InMemoryDppStoreTestAccess.versionsForProduct(store,
                dpp.getDppHeader().getUniqueProductIdentifier()));
        assertEquals(events, backend.findEventsByDppId(id));
    }

    @Test
    void unreadablePassportsAreIndistinguishableFromMissingOnes() throws Exception {
        String id = "core-required-grant-preflight";
        DigitalProductPassport dpp = passportWithLabel(id, "private-value", "Private label");
        mockMvc.perform(post("/v1/dpps").param("representation", "full").with(token("dpp-manufacturer"))
                        .contentType("application/json").content(codec.toExpandedJson(dpp)))
                .andExpect(status().isCreated());

        for (String candidate : List.of(id, id + "-missing")) {
            mockMvc.perform(get("/v1/dpps/{id}", candidate).with(token("unmapped-client")))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/v1/dpps/{id}", candidate).with(token("foreign-manufacturer")))
                    .andExpect(status().isNotFound());
            mockMvc.perform(get("/internal/dpps/{id}/events", candidate).with(token("foreign-manufacturer")))
                    .andExpect(status().isNotFound());
            mockMvc.perform(patch("/v1/dpps/{id}", candidate).with(token("foreign-manufacturer"))
                            .contentType("application/json").content("{\"dppStatus\":\"retired\"}"))
                    .andExpect(status().isNotFound());
            mockMvc.perform(patch("/v1/dpps/{id}/elements/{path}", candidate, "$.elements[1]")
                            .with(token("foreign-manufacturer")).contentType("application/json").content("\"New label\""))
                    .andExpect(status().isNotFound());
            mockMvc.perform(delete("/v1/dpps/{id}", candidate).with(token("foreign-manufacturer")))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    void scopeFiltersLookupAndEnumerationWithoutDisclosingForeignProductExistence() throws Exception {
        DigitalProductPassport local = passport("scope-local", "local");
        DigitalProductPassport base = passport("scope-foreign", "foreign");
        DigitalProductPassport foreign = base.toBuilder().dppHeader(base.getDppHeader().toBuilder()
                .economicOperatorId("urn:example:operator:foreign").build()).build();
        backend.create(local, Instant.now());
        backend.create(foreign, Instant.now());
        String localProduct = local.getDppHeader().getUniqueProductIdentifier();
        String foreignProduct = foreign.getDppHeader().getUniqueProductIdentifier();

        for (String product : List.of(foreignProduct, "urn:core:test:missing-product")) {
            mockMvc.perform(get("/v1/dppsByProductId/{id}", product).with(token("dpp-distributor")))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message[0].text").value("No DPP found"));
        }
        mockMvc.perform(post("/v1/dppsByProductIds").with(token("dpp-distributor"))
                        .contentType("application/json")
                        .content(new ObjectMapper().createObjectNode().set("productIdentifiers",
                                new ObjectMapper().valueToTree(List.of(foreignProduct, localProduct))).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.dppIdentifiers.length()").value(1))
                .andExpect(jsonPath("$.payload.dppIdentifiers[0]").value("scope-local"));
        mockMvc.perform(get("/internal/dpps").with(token("dpp-manufacturer")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.length()").value(1))
                .andExpect(jsonPath("$.payload[0]").value("scope-local"));
    }

    @Test
    void directServiceCreateRejectsUnverifiedJwtWithoutPersistingState() throws Exception {
        DigitalProductPassport dpp = passport("core-required-forged-service-jwt", "private-value");
        var forgedJwt = org.springframework.security.oauth2.jwt.Jwt.withTokenValue("not-a-verified-token")
                .header("alg", "none").issuer(ISSUER).subject("core-test-service")
                .claims(c -> c.putAll(demo.repo.testsupport.TestActors.claims("dpp-manufacturer"))).audience(List.of("dpp-repository")).build();

        assertThrows(RepoApiException.class, () -> repoService.createRequest(
                codec.toExpandedJson(dpp), DppRepresentation.FULL, forgedJwt));

        assertTrue(backend.findCurrentSnapshotByDppId("core-required-forged-service-jwt").isEmpty());
        assertTrue(InMemoryDppStoreTestAccess.versionsForProduct(store,
                dpp.getDppHeader().getUniqueProductIdentifier()).isEmpty());
        assertTrue(backend.findEventsByDppId("core-required-forged-service-jwt").isEmpty());

        DigitalProductPassport stored = passport("core-required-forged-read-update", "private-value");
        mockMvc.perform(post("/v1/dpps").param("representation", "full").with(token("dpp-manufacturer"))
                        .contentType("application/json").content(codec.toExpandedJson(stored)))
                .andExpect(status().isCreated());
        var before = backend.findCurrentSnapshotByDppId("core-required-forged-read-update").orElseThrow();
        int versionsBefore = InMemoryDppStoreTestAccess.versionsForProduct(store,
                stored.getDppHeader().getUniqueProductIdentifier()).size();
        int eventsBefore = backend.findEventsByDppId("core-required-forged-read-update").size();

        RepoApiException readDenied = assertThrows(RepoApiException.class,
                () -> repoService.readByIdRequest("core-required-forged-read-update", DppRepresentation.FULL, forgedJwt, true));
        assertEquals(DppStatusCode.ClientNotAuthorized, readDenied.statusCode());
        RepoApiException updateDenied = assertThrows(RepoApiException.class,
                () -> repoService.updateDataElementRequest("core-required-forged-read-update", "$.elements[0]",
                        new ObjectMapper().readTree("{\"elementId\":\"secret\",\"value\":\"tampered\"}"),
                        DppRepresentation.FULL, forgedJwt));
        assertEquals(DppStatusCode.ClientNotAuthorized, updateDenied.statusCode());
        assertEquals(before, backend.findCurrentSnapshotByDppId("core-required-forged-read-update").orElseThrow());
        assertEquals(versionsBefore, InMemoryDppStoreTestAccess.versionsForProduct(store,
                stored.getDppHeader().getUniqueProductIdentifier()).size());
        assertEquals(eventsBefore, backend.findEventsByDppId("core-required-forged-read-update").size());
    }

    @Test
    void directServiceRequiresTheActualAuthenticatedPrincipalInstance() throws Exception {
        var passport = passport("core-required-context-principal", "private-value");
        var verified = org.springframework.security.oauth2.jwt.Jwt.withTokenValue("context-test-token")
                .header("alg", "RS256").issuer(ISSUER).subject("core-test-service")
                .claims(c -> c.putAll(demo.repo.testsupport.TestActors.claims("dpp-manufacturer"))).audience(List.of("dpp-repository")).build();
        var copy = new org.springframework.security.oauth2.jwt.Jwt(verified.getTokenValue(),
                verified.getIssuedAt(), verified.getExpiresAt(), verified.getHeaders(), verified.getClaims());
        var context = org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken(
                verified, java.util.List.of()));
        org.springframework.security.core.context.SecurityContextHolder.setContext(context);
        try {
            String id = passport.getDppHeader().getDigitalProductPassportId();
            assertThrows(RepoApiException.class, () ->
                    repoService.createRequest(codec.toExpandedJson(passport), DppRepresentation.FULL, copy));
            assertTrue(backend.findCurrentSnapshotByDppId(id).isEmpty());
            repoService.createRequest(codec.toExpandedJson(passport), DppRepresentation.FULL, verified);
            assertThrows(RepoApiException.class, () ->
                    repoService.readByIdRequest(id, DppRepresentation.FULL, copy, true));
            assertEquals(id, repoService.readByIdRequest(id, DppRepresentation.FULL, verified, true)
                    .path("digitalProductPassportId").asText());
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
    }

    @Test
    void directLifecycleServiceOperationsFailClosedWithoutRequestAuthentication() {
        DigitalProductPassport dpp = passport("core-required-direct-service-operations", "private-value");
        assertEquals(DppStatusCode.ClientNotAuthorized,
                assertThrows(RepoApiException.class, () -> repoService.create(codec.toExpandedJson(dpp)))
                        .statusCode());
        assertEquals(DppStatusCode.ClientNotAuthorized,
                assertThrows(RepoApiException.class, () -> repoService.readById("core-required-direct-service-operations"))
                        .statusCode());
        assertEquals(DppStatusCode.ClientNotAuthorized,
                assertThrows(RepoApiException.class, () -> repoService.updateById(
                        "core-required-direct-service-operations", "{}" )).statusCode());
        assertTrue(backend.findCurrentSnapshotByDppId("core-required-direct-service-operations").isEmpty());
        assertTrue(backend.findEventsByDppId("core-required-direct-service-operations").isEmpty());
    }

    @Test
    void coreInvalidSemanticPolicyFailsClosed() {
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> new SecurityConfiguration().repositoryPolicy("secured",
                        "classpath:security/core-invalid-semantic-policy.json",
                        false, new DefaultResourceLoader(), new MockEnvironment(), semanticProfile));

        assertTrue(failure.getCause().getMessage().contains("Invalid access policy"));
        assertTrue(failure.getCause().getMessage().contains("Unknown, unresolved"));
    }

    @Test
    void syntheticPolicyRequiresExplicitLocalDemoTrustEvenInSecureDemoProfile() {
        var environment = new MockEnvironment();
        environment.setActiveProfiles("secure-demo");
        environment.setProperty("dpp.repo.security.local-demo", "false");
        var dpp4funContext = new demo.repo.profile.Dpp4FunRepositoryProfile().semanticProfileContext();

        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> new SecurityConfiguration().repositoryPolicy("secured",
                        "classpath:security/demo-access-policy.json", false, new DefaultResourceLoader(),
                        environment, dpp4funContext));

        assertTrue(failure.getCause().getMessage().contains("Synthetic policy"));

        var localDemoEnvironment = new MockEnvironment();
        localDemoEnvironment.setActiveProfiles("secure-demo");
        localDemoEnvironment.setProperty("dpp.repo.security.local-demo", "true");
        var policy = new SecurityConfiguration().repositoryPolicy("secured",
                "classpath:security/demo-access-policy.json", true, new DefaultResourceLoader(),
                localDemoEnvironment, dpp4funContext);
        assertEquals("synthetic-local-demo", policy.policyId());
    }

    @Test
    void anyScopedRolesSeeOnlyTheirFieldsOnEveryOrganizationsPassports() throws Exception {
        String id = "core-any-scope";
        DigitalProductPassport dpp = passportWithLabel(id, "private-value", "Public label");
        mockMvc.perform(post("/v1/dpps").param("representation", "full").with(token("dpp-manufacturer"))
                        .contentType("application/json").content(codec.toExpandedJson(dpp)))
                .andExpect(status().isCreated());
        String product = dpp.getDppHeader().getUniqueProductIdentifier();

        for (String route : List.of("/v1/dpps/" + id, "/v1/dppsByProductId/" + product)) {
            String body = mockMvc.perform(get(route).param("representation", "full").with(token("dpp-recycler")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.payload.digitalProductPassportId").value(id))
                    .andExpect(jsonPath("$.payload.elements.length()").value(1))
                    .andExpect(jsonPath("$.payload.elements[0].value").value("Public label"))
                    .andReturn().getResponse().getContentAsString();
            assertTrue(!body.contains("private-value"), route);
        }
        mockMvc.perform(get("/v1/dpps/" + id).param("representation", "compressed").with(token("dpp-recycler")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.label").value("Public label"))
                .andExpect(jsonPath("$.payload.secret").doesNotExist());
        mockMvc.perform(get("/v1/dpps/{id}/elements/{path}", id, "$.elements[1]").with(token("dpp-recycler")))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/v1/dpps/" + id).param("representation", "full").with(token("dpp-market-surveillance")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.elements[0].value").value("private-value"));

        mockMvc.perform(patch("/v1/dpps/{id}/elements/{path}", id, "$.elements[0]").param("representation", "compressed")
                        .with(token("dpp-repairer")).contentType("application/json").content("\"Repaired label\""))
                .andExpect(status().isOk());
        var stored = backend.findCurrentSnapshotByDppId(id).orElseThrow().dpp();
        assertEquals("Repaired label", ((SingleValuedDataElement) stored.getDataElements().get(1)).getValue());
        assertEquals("private-value", ((SingleValuedDataElement) stored.getDataElements().get(0)).getValue());

        mockMvc.perform(patch("/v1/dpps/" + id).param("representation", "compressed").with(token("dpp-repairer"))
                        .contentType("application/json").content("{\"secret\":\"overwritten\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/v1/dpps/" + id).param("representation", "compressed").with(token("dpp-recycler"))
                        .contentType("application/json").content("{\"label\":\"Recycler label\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/v1/dpps/" + id).with(token("dpp-repairer"))).andExpect(status().isForbidden());
        mockMvc.perform(get("/internal/dpps").with(token("dpp-repairer"))).andExpect(status().isForbidden());
        mockMvc.perform(get("/internal/dpps/" + id + "/events").with(token("dpp-repairer"))).andExpect(status().isForbidden());
        mockMvc.perform(post("/v1/dpps").param("representation", "full").with(token("dpp-repairer"))
                        .contentType("application/json").content(codec.toExpandedJson(passport("core-repairer-create", "x"))))
                .andExpect(status().isForbidden());
        assertTrue(backend.findCurrentSnapshotByDppId("core-repairer-create").isEmpty());
    }

    @Test
    void actorsActingForSeveralOrganizationsOwnAllOfThem() throws Exception {
        DigitalProductPassport home = passport("core-multi-home", "home-value");
        DigitalProductPassport foreign = passport("core-multi-foreign", "foreign-value");
        foreign = foreign.toBuilder().dppHeader(foreign.getDppHeader().toBuilder()
                .economicOperatorId("urn:example:operator:foreign").build()).build();
        for (DigitalProductPassport dpp : List.of(home, foreign)) {
            mockMvc.perform(post("/v1/dpps").param("representation", "full").with(token("multi-manufacturer"))
                            .contentType("application/json").content(codec.toExpandedJson(dpp)))
                    .andExpect(status().isCreated());
        }
        String listed = mockMvc.perform(get("/internal/dpps").with(token("multi-manufacturer")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(listed.contains("core-multi-home") && listed.contains("core-multi-foreign"));
        String homeOnly = mockMvc.perform(get("/internal/dpps").with(token("dpp-manufacturer")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(homeOnly.contains("core-multi-home") && !homeOnly.contains("core-multi-foreign"));
        mockMvc.perform(post("/v1/dppsByProductIds").with(token("multi-manufacturer")).contentType("application/json")
                        .content("{\"productIdentifiers\":[\"" + home.getDppHeader().getUniqueProductIdentifier() + "\",\""
                                + foreign.getDppHeader().getUniqueProductIdentifier() + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.dppIdentifiers.length()").value(2));
        mockMvc.perform(post("/v1/dppsByProductIds").with(token("multi-manufacturer")).contentType("application/json")
                        .content("{\"productIdentifiers\":[\"x\"],\"limit\":0}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(delete("/v1/dpps/core-multi-foreign").with(token("multi-manufacturer")))
                .andExpect(status().isNoContent());
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor token(String clientId) {
        return jwt().jwt(jwt -> jwt.issuer(ISSUER).subject("core-test-service")
                .claims(c -> c.putAll(demo.repo.testsupport.TestActors.claims(clientId))).audience(List.of("dpp-repository")));
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor fieldEditorToken() {
        return jwt().jwt(jwt -> jwt.issuer(ISSUER)
                .subject("616f2d74-1c1d-4d91-8c85-262f012ed039")
                .claims(c -> c.putAll(demo.repo.testsupport.TestActors.claims("dpp-authorized-representative")))
                .audience(List.of("dpp-repository")));
    }

    private static DigitalProductPassport passport(String id, String secret) {
        DppHeader header = new DppHeader.Builder().digitalProductPassportId(id)
                .uniqueProductIdentifier("urn:core:test:" + UUID.randomUUID()).granularity(Granularity.MODEL)
                .dppSchemaVersion("1").dppStatus("active").lastUpdated(Instant.parse("2026-11-23T12:00:00Z"))
                .economicOperatorId("urn:example:operator:cir4fun")
                .contentSpecificationIds(List.of(CORE_SPECIFICATION)).build();
        DataElement element = new SingleValuedDataElement.Builder().elementId("secret")
                .value(secret).build();
        return new DigitalProductPassport.Builder().dppHeader(header).dataElements(List.of(element)).build();
    }

    private static DigitalProductPassport passportWithLabel(String id, String secret, String label) {
        DigitalProductPassport base = passport(id, secret);
        DataElement labelElement = new SingleValuedDataElement.Builder().elementId("label")
                .dictionaryReference("urn:cir4fun:synthetic:core:field:label")
                .valueDataType("xsd:string").value(label).build();
        return base.toBuilder().dataElements(List.of(base.getDataElements().get(0), labelElement)).build();
    }
}
