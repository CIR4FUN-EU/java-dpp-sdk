package dpp.repository.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import dpp.repository.error.RepoApiException;
import dpp.repository.profile.RepositoryProfiles;
import dpp.repository.profile.RepositoryProfilesTestFactory;
import dpp.repository.repository.impl.memory.InMemoryDppRepoBackend;
import dpp.repository.repository.impl.memory.InMemoryDppStore;
import dpp.repo.payloads.DppRepresentation;
import dppsdk.core.model.DigitalProductPassport;
import dppsdk.core.model.DppHeader;
import dppsdk.core.model.Granularity;
import dppsdk.core.model.SingleValuedDataElement;
import dppsdk.core.transport.json.DppJsonCodec;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;

class R4DirectServiceAuthorizationProbeTest {
    @Test
    void createAtMustRejectDirectMutationInSecuredMode() throws Exception {
        var codec = new DppJsonCodec();
        var profiles = new RepositoryProfiles("core", RepositoryProfilesTestFactory.defaultAdapters());
        var objectMapper = new ObjectMapper();
        var backend = new InMemoryDppRepoBackend(new InMemoryDppStore(), codec, true);
        var service = new DppRepoService(backend, profiles, true,
                new DppPayloadConverter(codec, profiles, objectMapper),
                new DppIdentifierExtractor(), new DppMergePatchService(), new DppElementPathService(),
                Clock.systemUTC());
        Field mode = DppRepoService.class.getDeclaredField("securityMode");
        mode.setAccessible(true);
        mode.set(service, "secured");

        var header = new DppHeader.Builder().digitalProductPassportId("r4-direct-create")
                .uniqueProductIdentifier("r4-product").granularity(Granularity.MODEL).dppSchemaVersion("1")
                .dppStatus("active").lastUpdated(Instant.parse("2026-01-01T00:00:00Z"))
                .economicOperatorId("operator").build();
        DigitalProductPassport dpp = new DigitalProductPassport.Builder().dppHeader(header)
                .dataElements(List.of(new SingleValuedDataElement.Builder().elementId("generic")
                        .value("value").build())).build();

        assertThrows(RepoApiException.class, () -> service.createAt(dpp, Instant.now()),
                "secured mode must not permit direct service mutation without an authenticated request");
    }

    @Test
    void directlyConstructedServiceDefaultsToSecuredMode() {
        var codec = new DppJsonCodec();
        var profiles = new RepositoryProfiles("core", RepositoryProfilesTestFactory.defaultAdapters());
        var objectMapper = new ObjectMapper();
        var backend = new InMemoryDppRepoBackend(new InMemoryDppStore(), codec, true);
        var service = new DppRepoService(backend, profiles, true,
                new DppPayloadConverter(codec, profiles, objectMapper),
                new DppIdentifierExtractor(), new DppMergePatchService(), new DppElementPathService(),
                Clock.systemUTC());
        var header = new DppHeader.Builder().digitalProductPassportId("direct-constructor-create")
                .uniqueProductIdentifier("direct-constructor-product").granularity(Granularity.MODEL).dppSchemaVersion("1")
                .dppStatus("active").lastUpdated(Instant.parse("2026-01-01T00:00:00Z"))
                .economicOperatorId("operator").build();
        DigitalProductPassport dpp = new DigitalProductPassport.Builder().dppHeader(header)
                .dataElements(List.of(new SingleValuedDataElement.Builder().elementId("generic")
                        .value("value").build())).build();

        assertThrows(RepoApiException.class, () -> service.createAt(dpp, Instant.now()));
        org.junit.jupiter.api.Assertions.assertTrue(backend.findCurrentSnapshotByDppId("direct-constructor-create").isEmpty());
        org.junit.jupiter.api.Assertions.assertTrue(backend.findEventsByDppId("direct-constructor-create").isEmpty());
    }
}
