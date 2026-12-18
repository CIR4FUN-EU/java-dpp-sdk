package dpp.repository;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@SpringBootTest
class RunnableRepositoryOpenApiTest {
    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper mapper;

    @Test
    void createsPassportWithTheDisplayedRepresentationAndBody() throws Exception {
        JsonNode operation = spec().at("/paths/~1v1~1dpps/post");
        JsonNode body = operation.at("/requestBody/content/application~1json/example");
        assertFalse(body.isMissingNode(), "A single runnable create body must be prefilled");
        mvc.perform(post("/v1/dpps").param("representation", example(operation, "representation"))
                        .contentType("application/json").content(body.toString()))
                .andExpect(status().isCreated());
    }

    @Test
    void deleteTargetsThePassportCreatedInTheSameWalkthrough() throws Exception {
        JsonNode first = spec();
        JsonNode second = spec();
        JsonNode create = first.at("/paths/~1v1~1dpps/post");
        JsonNode body = create.at("/requestBody/content/application~1json/example");
        String id = body.path("digitalProductPassportId").asText();
        assertEquals(id, example(first.at("/paths/~1v1~1dpps~1{dppId}/delete"), "dppId"));
        assertNotEquals(id, second.at("/paths/~1v1~1dpps/post/requestBody/content/application~1json/example/"
                + "digitalProductPassportId").asText());
        mvc.perform(post("/v1/dpps").param("representation", example(create, "representation"))
                        .contentType("application/json").content(body.toString()))
                .andExpect(status().isCreated());
        mvc.perform(delete("/v1/dpps/{dppId}", id)).andExpect(status().isNoContent());
        mvc.perform(get("/v1/dpps/49192c87-20c8-4b6f-88de-48b56ca4c211")).andExpect(status().isOk());
    }

    @Test
    void prefilledPublicAndHistoricalReadsFindTheirFixtures() throws Exception {
        JsonNode paths = spec().path("paths");
        JsonNode publicRead = paths.path("/v1/dpps/{dppId}").path("get");
        mvc.perform(get("/v1/dpps/{dppId}", example(publicRead, "dppId")))
                .andExpect(status().isOk());
        JsonNode history = paths.path("/v1/dppsByIdAndDate/{dppId}").path("get");
        mvc.perform(get("/v1/dppsByIdAndDate/{dppId}", example(history, "dppId"))
                        .param("date", example(history, "date")))
                .andExpect(status().isOk());
    }

    private JsonNode spec() throws Exception {
        return mapper.readTree(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray());
    }

    private static String example(JsonNode operation, String name) {
        for (JsonNode parameter : operation.path("parameters")) {
            if (name.equals(parameter.path("name").asText())) {
                String value = parameter.path("example").asText();
                assertFalse(value.isBlank(), "Missing example for " + name);
                return value;
            }
        }
        throw new AssertionError("Missing parameter " + name);
    }
}

@SpringBootTest(properties = {"dpp.repo.profile=core",
        "dpp.repo.security.policy=classpath:security/core-required-access-policy.json"})
class RunnableCoreRepositoryOpenApiTest extends RunnableRepositoryOpenApiTest {
}
