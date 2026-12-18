package dpp.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import dpp.repository.repository.DppRepoBackend;
import dpp.repository.repository.impl.memory.InMemoryDppStore;
import dpp.repository.repository.impl.memory.InMemoryDppStoreTestAccess;
import dpp.repository.repository.CurrentDppSnapshot;
import dpp.repository.bootstrap.PostmanSeedData;

@SpringBootTest(properties = {
        "spring.profiles.active=secure-demo",
        "dpp.repo.profile=dpp4fun",
        "dpp.repo.backend=memory",
        "dpp.repo.events.enabled=false",
        "dpp.repo.security.mode=secured",
        "dpp.repo.security.issuer=http://localhost/realms/cir4fun",
        "dpp.repo.security.jwk-set-uri=http://keycloak:8080/realms/cir4fun/protocol/openid-connect/certs",
        "dpp.repo.security.audience=dpp-repository",
        "dpp.repo.security.local-demo=true",
        "dpp.repo.security.policy=classpath:security/demo-access-policy.json",
        "dpp.repo.security.swagger.enabled=true",
        "logging.level.root=WARN"
})
@AutoConfigureMockMvc
class SecureRepositoryEventsDisabledTest {
    @Autowired MockMvc mockMvc;
    @Autowired DppRepoBackend backend;
    @Autowired InMemoryDppStore store;

    @Test
    void requiredMemoryEventsOffKeepsCanonicalRevisionAndRecordsNoEvents() throws Exception {
        CurrentDppSnapshot before = backend.findCurrentSnapshotByDppId(PostmanSeedData.DPP_ID).orElseThrow();
        int versionsBefore = InMemoryDppStoreTestAccess.versionsForProduct(store,
                before.dpp().getDppHeader().getUniqueProductIdentifier()).size();
        assertEquals(0, backend.findEventsByDppId(PostmanSeedData.DPP_ID).size());

        mockMvc.perform(patch("/v1/dpps/" + PostmanSeedData.DPP_ID
                        + "/elements/$.elements[1].elements[5]?representation=full")
                        .with(jwt().jwt(token -> token.issuer("http://localhost/realms/cir4fun")
                                .subject("service-account").claims(c -> c.putAll(dpp.repository.testsupport.TestActors.claims("dpp-distributor")))
                                .audience(List.of("dpp-repository"))))
                        .contentType("application/json")
                        .content("{\"elementId\":\"brand\",\"objectType\":\"SingleValuedDataElement\",\"value\":\"denied\"}"))
                .andExpect(status().isForbidden());

        CurrentDppSnapshot after = backend.findCurrentSnapshotByDppId(PostmanSeedData.DPP_ID).orElseThrow();
        assertEquals(before.versionNo(), after.versionNo());
        assertEquals(versionsBefore, InMemoryDppStoreTestAccess.versionsForProduct(store,
                before.dpp().getDppHeader().getUniqueProductIdentifier()).size());
        assertEquals(0, backend.findEventsByDppId(PostmanSeedData.DPP_ID).size());
    }
}
