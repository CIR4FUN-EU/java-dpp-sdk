package dpp.repository;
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

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.http.ResponseEntity;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dppsdk.core.transport.json.DppJsonCodec;
import dpp.repository.bootstrap.PostmanSeedData;

@SpringBootTest(properties = {
        "dpp.repo.security.mode=secured",
        "spring.profiles.active=secure-demo",
        "dpp.repo.security.issuer=http://localhost/realms/cir4fun",
        "dpp.repo.security.jwk-set-uri=http://keycloak:8080/realms/cir4fun/protocol/openid-connect/certs",
        "dpp.repo.security.audience=dpp-repository",
        "dpp.repo.security.local-demo=true",
        "dpp.repo.security.policy=classpath:security/demo-access-policy.json",
        "dpp.repo.security.swagger.enabled=true"
}, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@AutoConfigureTestRestTemplate
class SecureRepositoryControllerTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private TestRestTemplate httpClient;
    @MockitoSpyBean private DppRepoBackend backend;
    @Autowired private Environment environment;

    @Test
    void localSecureDemoConfigurationEnablesItsSyntheticFixtures() {
        assertTrue(environment.acceptsProfiles(org.springframework.core.env.Profiles.of("secure-demo")));
        assertTrue(environment.getProperty("dpp.repo.security.local-demo", Boolean.class, false));
        assertTrue(backend.existsAnyByDppId(PostmanSeedData.DPP_ID));
    }

    @Test
    void actualHttpReturnsPublicDisclosureWithoutTokenAndKeepsOtherProtectedRoutesClosed() throws Exception {
        ResponseEntity<String> protectedRead = httpClient.getForEntity(
                "/v1/dpps/{id}", String.class, PostmanSeedData.DPP_ID);
        assertEquals(200, protectedRead.getStatusCode().value());
        assertTrue(protectedRead.getBody().contains("\"brand\":\"Cir4Fun\""));
        assertTrue(!protectedRead.getBody().contains("serialNumber"));
        ResponseEntity<String> disabledIds = httpClient.getForEntity("/internal/dpps", String.class);
        assertEquals(401, disabledIds.getStatusCode().value());
    }

    @Test
    void publicReadIsAnonymousAndContainsOnlySyntheticAllowlistedData() throws Exception {
        mockMvc.perform(get("/v1/dpps/" + PostmanSeedData.DPP_ID).param("representation", "full"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.data.nameplate.brand").value("Cir4Fun"))
                .andExpect(jsonPath("$.payload.data.nameplate.serialNumber").doesNotExist())
                .andExpect(jsonPath("$.payload.dppHeader").doesNotExist());
        mockMvc.perform(get("/v1/dpps/" + PostmanSeedData.DPP_ID)
                        .header("Authorization", "Bearer malformed"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void sameReadUrlReturnsPublicWithoutTokenAndFullWithAuthorizedToken() throws Exception {
        String path = "/v1/dpps/" + PostmanSeedData.DPP_ID;
        mockMvc.perform(get(path).header("Authorization", "Bearer malformed"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get(path).with(jwt().jwt(token -> token
                        .issuer("http://localhost/realms/cir4fun").subject("service-account")
                        .claims(c -> c.putAll(dpp.repository.testsupport.TestActors.claims("dpp-distributor"))).audience(java.util.List.of("dpp-repository")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.economicOperatorId")
                        .value("urn:example:operator:cir4fun"));
    }

    @Test
    void securedCompleteReadUsesTheCanonicalSnapshot() throws Exception {
        mockMvc.perform(get("/v1/dpps/" + PostmanSeedData.DPP_ID).param("representation", "full")
                        .with(jwt().jwt(token -> token.issuer("http://localhost/realms/cir4fun")
                                .subject("service-account").claims(c -> c.putAll(dpp.repository.testsupport.TestActors.claims("dpp-distributor")))
                                .audience(java.util.List.of("dpp-repository")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.digitalProductPassportId").value(PostmanSeedData.DPP_ID));

        verify(backend).findCurrentSnapshotByDppId(PostmanSeedData.DPP_ID);
        verify(backend, never()).findCurrentByDppId(PostmanSeedData.DPP_ID);
    }

    @Test
    void foreignOrganizationCannotReadOrUseAlternateRoutes() throws Exception {
        CurrentDppSnapshot before = backend.findCurrentSnapshotByDppId(PostmanSeedData.DPP_ID).orElseThrow();
        var eventsBefore = backend.findEventsByDppId(PostmanSeedData.DPP_ID);
        mockMvc.perform(get("/v1/dpps/" + PostmanSeedData.DPP_ID).with(jwt().jwt(token -> token
                        .issuer("http://localhost/realms/cir4fun").subject("service-account")
                        .claims(c -> c.putAll(dpp.repository.testsupport.TestActors.claims("foreign-distributor"))).audience(java.util.List.of("dpp-repository")))))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/v1/dpps/" + PostmanSeedData.DPP_ID).with(jwt().jwt(token -> token
                        .issuer("http://localhost/realms/cir4fun").subject("service-account")
                        .claims(c -> c.putAll(dpp.repository.testsupport.TestActors.claims("unmapped-client"))).audience(java.util.List.of("dpp-repository")))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/v1/dpps/00000000-0000-0000-0000-000000000000")
                        .with(jwt().jwt(token -> token.issuer("http://localhost/realms/cir4fun")
                                .subject("service-account").claims(c -> c.putAll(dpp.repository.testsupport.TestActors.claims("dpp-distributor")))
                                .audience(java.util.List.of("dpp-repository")))))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/v1/dpps/" + PostmanSeedData.DPP_ID
                        + "/elements/$.elements[1].elements[7]?representation=full")
                        .with(jwt().jwt(token -> token.issuer("http://localhost/realms/cir4fun")
                                .subject("service-account").claims(c -> c.putAll(dpp.repository.testsupport.TestActors.claims("foreign-manufacturer")))
                                .audience(java.util.List.of("dpp-repository"))))
                        .contentType("application/json")
                        .content("{\"elementId\":\"brand\",\"objectType\":\"SingleValuedDataElement\",\"value\":\"foreign-write\"}"))
                .andExpect(status().isNotFound());
        assertEquals(before, backend.findCurrentSnapshotByDppId(PostmanSeedData.DPP_ID).orElseThrow());
        assertEquals(eventsBefore, backend.findEventsByDppId(PostmanSeedData.DPP_ID));
    }

    @Test
    void missingTargetedUpdateHasTheSameConcealedMessageAsForeignOwnership() throws Exception {
        String foreignId = PostmanSeedData.DPP_ID;
        String missingId = "00000000-0000-0000-0000-000000000000";
        var snapshot = backend.findCurrentSnapshotByDppId(foreignId).orElseThrow();
        var events = backend.findEventsByDppId(foreignId);
        ObjectMapper mapper = new ObjectMapper();
        JsonNode expected = mapper.readTree("""
                {"statusCode":"ClientErrorResourceNotFound","payload":null,
                 "message":[{"messageType":"Error","text":"No DPP found","code":"DPP_NOT_FOUND"}]}
                """);
        for (String id : java.util.List.of(foreignId, missingId)) {
            for (String selector : java.util.List.of("$.elements[1].elements[7]", "$", "$.elements[*]", "$.elements[999]")) {
                var response = mockMvc.perform(patch("/v1/dpps/{id}/elements/{path}", id, selector)
                                .param("representation", "full")
                                .with(jwt().jwt(token -> token.issuer("http://localhost/realms/cir4fun")
                                        .subject("service-account").claims(c -> c.putAll(dpp.repository.testsupport.TestActors.claims("foreign-manufacturer")))
                                        .audience(java.util.List.of("dpp-repository"))))
                                .contentType("application/json")
                                .content("{\"elementId\":\"brand\",\"objectType\":\"SingleValuedDataElement\",\"value\":\"test\"}"))
                        .andExpect(status().isNotFound()).andReturn().getResponse();
                JsonNode body = mapper.readTree(response.getContentAsString());
                ((com.fasterxml.jackson.databind.node.ObjectNode) body.path("message").get(0))
                        .remove(java.util.List.of("correlationId", "timestamp"));
                assertEquals(expected, body);
            }
        }
        assertEquals(snapshot, backend.findCurrentSnapshotByDppId(foreignId).orElseThrow());
        assertEquals(events, backend.findEventsByDppId(foreignId));
        assertTrue(backend.findCurrentSnapshotByDppId(missingId).isEmpty());
    }

    @Test
    void unspecifiedRoutesRemainGeneric404ForAnonymousAndVerifiedCallers() throws Exception {
        var routes = java.util.List.of(
                post("/"),
                get("/not-a-repository-route"));
        String genericBody = "{\"statusCode\":\"ClientErrorResourceNotFound\",\"payload\":null}";
        for (var route : routes) {
            for (String clientId : java.util.Arrays.asList(null, "dpp-distributor", "dpp-manufacturer")) {
                var request = clientId == null ? route : route.with(jwt().jwt(token -> token
                        .issuer("http://localhost/realms/cir4fun").subject("service-account")
                        .claims(c -> c.putAll(dpp.repository.testsupport.TestActors.claims(clientId))).audience(java.util.List.of("dpp-repository"))));
                mockMvc.perform(request).andExpect(status().isNotFound())
                        .andExpect(content().json(genericBody, true));
            }
        }
    }

    @Test
    void secureOpenApiDocumentsOnlyAvailableRoutesAndBearerProtection() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.paths['/demo/views/dpps/{dppId}']").doesNotExist())
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].get.responses['401']").exists())
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}/elements/{elementIdPath}'].patch.description")
                        .value(org.hamcrest.Matchers.containsString("write grant")))
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].get.security.length()").value(2))
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].get.security[0].bearerAuth").doesNotExist())
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].get.security[1].bearerAuth").isEmpty())
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].get.description")
                        .value(org.hamcrest.Matchers.containsString("Without Authorization, returns the allowlisted public projection")))
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].get.responses['401'].content").doesNotExist())
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].get.responses['403'].content['application/json'].schema.$ref")
                        .value("#/components/schemas/DppApiResponse"))
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].get.responses['404'].content['application/json'].schema.$ref")
                        .value("#/components/schemas/DppApiResponse"))
                .andExpect(jsonPath("$.paths['/v1/dpps'].post.responses['404']").doesNotExist())
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].patch.security[0].bearerAuth").isEmpty())
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].delete.security[0].bearerAuth").isEmpty())
                .andExpect(jsonPath("$.paths['/internal/dpps'].get.security[0].bearerAuth").isEmpty());
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }

    @Test
    void deniedTargetedWriteDoesNotChangeRevisionOrExistingEvents() throws Exception {
        String dppId = PostmanSeedData.DPP_ID;
        CurrentDppSnapshot before = backend.findCurrentSnapshotByDppId(dppId).orElseThrow();
        var eventsBefore = backend.findEventsByDppId(dppId);
        String updatePath = "/v1/dpps/" + dppId + "/elements/$.elements[1].elements[7]?representation=full";
        mockMvc.perform(patch(updatePath)
                        .with(jwt().jwt(token -> token.issuer("http://localhost/realms/cir4fun")
                                .subject("service-account").claims(c -> c.putAll(dpp.repository.testsupport.TestActors.claims("dpp-distributor")))
                                .audience(java.util.List.of("dpp-repository"))))
                        .contentType("application/json")
                        .content("{\"elementId\":\"brand\",\"objectType\":\"SingleValuedDataElement\",\"value\":\"denied\"}"))
                .andExpect(status().isForbidden());
        CurrentDppSnapshot after = backend.findCurrentSnapshotByDppId(dppId).orElseThrow();
        assertEquals(before.versionNo(), after.versionNo());
        assertEquals(eventsBefore, backend.findEventsByDppId(dppId));
    }

    @Test
    void mappedEditorCanPerformTheConfiguredTargetedUpdate() throws Exception {
        String dppId = PostmanSeedData.DPP_ID;
        String updatePath = "/v1/dpps/" + dppId + "/elements/$.elements[1].elements[7]?representation=full";
        var editor = jwt().jwt(token -> token.issuer("http://localhost/realms/cir4fun")
                .subject("service-account").claims(c -> c.putAll(dpp.repository.testsupport.TestActors.claims("dpp-manufacturer")))
                .audience(java.util.List.of("dpp-repository")));

        mockMvc.perform(patch(updatePath).with(editor).contentType("application/json")
                        .content("{\"elementId\":\"brand\",\"objectType\":\"SingleValuedDataElement\",\"value\":\"R4 authorized update\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.value").value("R4 authorized update"));

        mockMvc.perform(patch(updatePath).with(editor).contentType("application/json")
                        .content("{\"elementId\":\"brand\",\"objectType\":\"SingleValuedDataElement\",\"value\":\"Cir4Fun\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void dpp4funEditorCanWholeUpdateAndDeleteOnlyWithinItsOrganization() throws Exception {
        String id = "urn:uuid:" + java.util.UUID.randomUUID();
        String productId = "urn:test:" + java.util.UUID.randomUUID();
        var passport = PostmanSeedData.createSwaggerDpp("dpp4fun", id, productId);
        var codec = new DppJsonCodec();
        mockMvc.perform(post("/v1/dpps").param("representation", "full")
                        .with(jwt().jwt(token -> token.issuer("http://localhost/realms/cir4fun")
                                .subject("service-account").claims(c -> c.putAll(dpp.repository.testsupport.TestActors.claims("dpp-manufacturer")))
                                .audience(java.util.List.of("dpp-repository"))))
                        .contentType("application/json").content(codec.toExpandedJson(passport)))
                .andExpect(status().isCreated());
        CurrentDppSnapshot before = backend.findCurrentSnapshotByDppId(id).orElseThrow();
        var reader = jwt().jwt(token -> token.issuer("http://localhost/realms/cir4fun")
                .subject("service-account").claims(c -> c.putAll(dpp.repository.testsupport.TestActors.claims("dpp-distributor")))
                .audience(java.util.List.of("dpp-repository")));
        mockMvc.perform(patch("/v1/dpps/{id}", id).param("representation", "full").with(reader)
                        .contentType("application/json").content("{\"dppStatus\":\"retired\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/v1/dpps/{id}", id).with(reader)).andExpect(status().isForbidden());
        assertEquals(before, backend.findCurrentSnapshotByDppId(id).orElseThrow());

        mockMvc.perform(patch("/v1/dpps/{id}", id).param("representation", "full")
                        .with(jwt().jwt(token -> token.issuer("http://localhost/realms/cir4fun")
                                .subject("service-account").claims(c -> c.putAll(dpp.repository.testsupport.TestActors.claims("dpp-manufacturer")))
                                .audience(java.util.List.of("dpp-repository"))))
                        .contentType("application/json").content("{\"dppStatus\":\"retired\"}"))
                .andExpect(status().isOk());
        assertEquals("retired", backend.findCurrentSnapshotByDppId(id).orElseThrow()
                .dpp().getDppHeader().getDppStatus());
        mockMvc.perform(delete("/v1/dpps/{id}", id)
                        .with(jwt().jwt(token -> token.issuer("http://localhost/realms/cir4fun")
                                .subject("service-account").claims(c -> c.putAll(dpp.repository.testsupport.TestActors.claims("dpp-manufacturer")))
                                .audience(java.util.List.of("dpp-repository")))))
                .andExpect(status().isNoContent());
        assertTrue(backend.findCurrentSnapshotByDppId(id).isEmpty());
    }

    @Test
    void mappedFieldEditorCanReadAndCorrectBrandButCannotCreate() throws Exception {
        String dppId = PostmanSeedData.DPP_ID;
        String updatePath = "/v1/dpps/" + dppId + "/elements/$.elements[1].elements[7]?representation=full";
        var fieldEditor = jwt().jwt(token -> token.issuer("http://localhost/realms/cir4fun")
                .subject("616f2d74-1c1d-4d91-8c85-262f012ed039")
                .claims(c -> c.putAll(dpp.repository.testsupport.TestActors.claims("dpp-authorized-representative")))
                .audience(java.util.List.of("dpp-repository")));
        var before = backend.findCurrentSnapshotByDppId(dppId).orElseThrow();

        mockMvc.perform(get("/v1/dpps/" + dppId).with(fieldEditor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.economicOperatorId").value("urn:example:operator:cir4fun"));
        mockMvc.perform(patch(updatePath).with(fieldEditor).contentType("application/json")
                        .content("{\"elementId\":\"brand\",\"objectType\":\"SingleValuedDataElement\",\"value\":\"Field editor correction\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.value").value("Field editor correction"));
        var updated = backend.findCurrentSnapshotByDppId(dppId).orElseThrow();
        assertEquals(before.versionNo() + 1, updated.versionNo());

        var copy = before.dpp().toBuilder().dppHeader(before.dpp().getDppHeader().toBuilder()
                .digitalProductPassportId("field-editor-create-denied").build()).build();
        mockMvc.perform(post("/v1/dpps").param("representation", "full").with(fieldEditor)
                        .contentType("application/json").content(new dppsdk.core.transport.json.DppJsonCodec().toExpandedJson(copy)))
                .andExpect(status().isForbidden());
        assertTrue(backend.findCurrentSnapshotByDppId("field-editor-create-denied").isEmpty());
        assertEquals(updated, backend.findCurrentSnapshotByDppId(dppId).orElseThrow());

        mockMvc.perform(patch(updatePath).with(fieldEditor).contentType("application/json")
                        .content("{\"elementId\":\"brand\",\"objectType\":\"SingleValuedDataElement\",\"value\":\"Cir4Fun\"}"))
                .andExpect(status().isOk());
    }
}
