package dpp.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "dpp.repo.events.enabled=false")
@AutoConfigureMockMvc
class RepositoryEventsOpenApiTest {
    @Autowired
    private MockMvc mockMvc;

    @Test
    void documentsTheBodylessResponseWhenLifecycleEventsAreDisabled() throws Exception {
        mockMvc.perform(get("/internal/dpps/{dppId}/events", "49192c87-20c8-4b6f-88de-48b56ca4c211"))
                .andExpect(status().isNotImplemented())
                .andExpect(content().string(""));

        String operation = "$.paths['/internal/dpps/{dppId}/events'].get";
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(operation + ".operationId").value("readEvents"))
                .andExpect(jsonPath(operation + ".responses['501'].description").value("Repository lifecycle events are disabled"))
                .andExpect(jsonPath(operation + ".responses['501'].content").doesNotHaveJsonPath());
    }
}
