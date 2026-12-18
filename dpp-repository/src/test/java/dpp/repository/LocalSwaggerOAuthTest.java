package dpp.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@SpringBootTest(properties = {
        "spring.profiles.active=secure-demo",
        "dpp.repo.security.mode=secured",
        "dpp.repo.security.local-demo=true",
        "dpp.repo.security.swagger.enabled=true",
        "dpp.repo.security.swagger.oauth.enabled=true",
        "dpp.repo.security.issuer=http://localhost:28180/realms/cir4fun",
        "dpp.repo.security.jwk-set-uri=http://localhost:28180/realms/cir4fun/protocol/openid-connect/certs",
        "dpp.repo.security.audience=dpp-repository",
})
class LocalSwaggerOAuthTest {
    @Autowired
    MockMvc mvc;

    @Test
    void bundledFieldEditorHasCompleteReadButCannotCreate() throws Exception {
        var editor = jwt().jwt(token -> token.issuer("http://localhost:28180/realms/cir4fun")
                .subject("616f2d74-1c1d-4d91-8c85-262f012ed039").claims(c -> c.putAll(dpp.repository.testsupport.TestActors.claims("dpp-authorized-representative"))));
        var stored = (com.fasterxml.jackson.databind.node.ObjectNode) new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(mvc.perform(get("/v1/dpps/49192c87-20c8-4b6f-88de-48b56ca4c211")
                        .param("representation", "full").with(editor))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("payload");
        stored.put("digitalProductPassportId", "field-editor-create-denied");
        mvc.perform(post("/v1/dpps").param("representation", "full").with(editor)
                        .contentType("application/json").content(stored.toString()))
                .andExpect(status().isForbidden());
    }

    @Test
    void securedModeRootRedirectsToSwaggerWhenSwaggerIsEnabled() throws Exception {
        mvc.perform(get("/"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "/swagger-ui/index.html"));
    }

    @Test
    void secureOperationsExplainGrantsAndConcealment() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].get.description", containsString("filtered to the fields")))
                .andExpect(jsonPath("$.paths['/v1/dpps'].post.description", containsString("OWN_ORGANIZATION")))
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}/elements/{elementIdPath}'].patch.description",
                        containsString("write grant")))
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].get.responses['404'].description",
                        containsString("organization")));
    }

    @Test
    void secureForbiddenAndConcealedResponsesShowTheirActualStatusCodes() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].get.responses['403']"
                        + ".content['application/json'].example.statusCode").value("ClientForbidden"))
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].get.responses['404']"
                        + ".content['application/json'].example.statusCode").value("ClientErrorResourceNotFound"))
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].get.responses['404']"
                        + ".content['application/json'].example.message[0].text").value("No DPP found"))
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].get.responses['404']"
                        + ".content['application/json'].example.message[0].code").value("DPP_NOT_FOUND"));
    }

    @Test
    void arbitraryJsonNodeSchemaDoesNotExposeJacksonBeanIntrospectionProperties() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.JsonNode.properties").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.JsonNode.type").doesNotExist());
    }

    @Test
    void secureSwaggerShowsSyntheticCanonicalReadResponseExample() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].get.responses['200']"
                        + ".content['application/json'].examples['Runnable complete representation']"
                        + ".value.statusCode").value("Success"))
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].get.responses['200']"
                        + ".content['application/json'].examples['Runnable complete representation']"
                        + ".value.payload.digitalProductPassportId").isString())
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].get.responses['200']"
                        + ".content['application/json'].examples['Runnable complete representation']"
                        + ".value.payload.elements").isArray());
    }

    @Test
    void secureFieldEditorSwaggerUpdateUsesSeededPassportWithoutCreatePrerequisite() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}/elements/{elementIdPath}']"
                        + ".patch.parameters[?(@.name == 'dppId' && @.example == '49192c87-20c8-4b6f-88de-48b56ca4c211')]"
                        ).exists())
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}/elements/{elementIdPath}'].patch.description",
                        org.hamcrest.Matchers.not(containsString("Run Create first"))))
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}/elements/{elementIdPath}'].patch.description",
                        containsString("without creating a DPP")));
    }

    @Test
    void advertisesLocalAuthorizationCodeAndKeepsPublicRoutesAnonymous() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.demoAuthorization.flows.authorizationCode.tokenUrl")
                        .value("http://localhost:28180/realms/cir4fun/protocol/openid-connect/token"))
                .andExpect(jsonPath("$.paths['/v1/dpps'].post.security[0].demoAuthorization").isEmpty())
                .andExpect(jsonPath("$.paths['/v1/dpps'].post.requestBody.content['application/json'].example.elements")
                        .isArray())
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].patch.security[0].demoAuthorization").isEmpty())
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].patch.description", containsString("write grant")))
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].delete.security[0].demoAuthorization").isEmpty())
                .andExpect(jsonPath("$.paths['/v1/dpps/{dppId}'].delete.description", containsString("OWN_ORGANIZATION")));
        mvc.perform(get("/v1/dpps/49192c87-20c8-4b6f-88de-48b56ca4c211"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payload.data.nameplate.brand").value("Cir4Fun"))
                .andExpect(jsonPath("$.payload.data.nameplate.serialNumber").doesNotExist());
        mvc.perform(get("/swagger-ui/swagger-initializer.js")).andExpect(status().isOk())
                .andExpect(content().string(containsString("usePkceWithAuthorizationCodeGrant")))
                .andExpect(content().string(containsString("HideRequestCredentials")))
                .andExpect(content().string(containsString("requestInterceptor")))
                .andExpect(content().string(containsString("DemoKeycloakSignOut")))
                .andExpect(content().string(containsString("window.location.hostname === \"127.0.0.1\"")))
                .andExpect(content().string(containsString("Sign out")))
                .andExpect(content().string(containsString("post_logout_redirect_uri")))
                .andExpect(content().string(containsString("}\n,\nfunction DemoKeycloakSignOut")))
                .andExpect(content().string(containsString("AuthorizeBtnContainer:")));
    }
}
