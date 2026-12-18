package dpp.repository.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import dpp.repository.repository.DppRepoBackend;
import dppsdk.core.model.DppHeader;
import dppsdk.core.model.DigitalProductPassport;
import dppsdk.core.model.Granularity;
import dppsdk.core.transport.json.DppJsonCodec;

@SpringBootTest(properties = {
        "spring.profiles.active=secure-demo",
        "dpp.repo.profile=core",
        "dpp.repo.backend=memory",
        "dpp.repo.events.enabled=false",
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
class CoreSecuredModeEventsDisabledTest {
    private static final String SPECIFICATION = "urn:cir4fun:synthetic:core:1";

    @Autowired MockMvc mockMvc;
    @Autowired DppRepoBackend backend;
    @Autowired DppJsonCodec codec;

    @Test
    void requiredAuthorizedWritePersistsCanonicalRevisionWithoutEvent() throws Exception {
        String id = "core-required-events-disabled";
        DppHeader header = new DppHeader.Builder().digitalProductPassportId(id)
                .uniqueProductIdentifier("urn:core:test:" + UUID.randomUUID()).granularity(Granularity.MODEL)
                .dppSchemaVersion("1").dppStatus("active").lastUpdated(Instant.parse("2026-11-23T12:00:00Z"))
                .economicOperatorId("urn:example:operator:cir4fun").contentSpecificationIds(List.of(SPECIFICATION))
                .build();
        DigitalProductPassport passport = new DigitalProductPassport.Builder().dppHeader(header).build();

        mockMvc.perform(post("/v1/dpps").param("representation", "full")
                        .with(jwt().jwt(token -> token.issuer("http://localhost/realms/core-test")
                                .subject("core-test-service").claims(c -> c.putAll(dpp.repository.testsupport.TestActors.claims("dpp-manufacturer")))
                                .audience(List.of("dpp-repository"))))
                        .contentType("application/json").content(codec.toExpandedJson(passport)))
                .andExpect(status().isCreated());

        assertEquals(1, backend.findCurrentSnapshotByDppId(id).orElseThrow().versionNo());
        assertEquals(0, backend.findEventsByDppId(id).size());
    }
}
