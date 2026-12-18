package dpp.repository.service;
import dppsdk.core.lifecycle.DppLifecycleEventType;

import dpp.repository.repository.impl.memory.InMemoryDppStoreTestAccess;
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

import com.fasterxml.jackson.databind.ObjectMapper;
import dpp.repository.testsupport.DemoDppFactory;
import dpp.repository.profile.RepositoryProfiles;
import dpp.repository.profile.RepositoryProfilesTestFactory;
import dpp.repo.payloads.DppRepresentation;
import dpp.repo.payloads.DppStatusCode;
import dpp.repo.payloads.ReadDppIdsRequest;
import dpp.repo.payloads.ReadDppIdsResponse;
import dppsdk.core.model.DigitalProductPassport;
import dppsdk.core.transport.json.DppJsonCodec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DppQueryOperationsTest {
    private final DppJsonCodec codec = new DppJsonCodec();
    private final InMemoryDppStore store = new InMemoryDppStore();
    private final InMemoryDppRepoBackend backend = new InMemoryDppRepoBackend(store, codec, true);
    private final RepositoryProfiles profiles = RepositoryProfilesTestFactory.defaults();
    private final DppPayloadConverter converter = new DppPayloadConverter(codec, profiles, new ObjectMapper());
    private final DppQueryOperations operations = new DppQueryOperations(backend, converter,
            new DppElementPathService(), true);
    private final DigitalProductPassport passport =
            new DemoDppFactory().createValidBedDpp().asDigitalProductPassport();
    private final Instant createdAt = Instant.parse("2026-01-01T00:00:00Z");

    @BeforeEach
    void seedOnePassport() {
        InMemoryDppStoreTestAccess.clear(store);
        backend.create(passport, createdAt);
    }

    @Test
    void batchCursorOffsetsTheInputListAndDefaultLimitIsFifty() {
        List<String> products = java.util.stream.IntStream.range(0, 51)
                .mapToObj(index -> index == 0 ? "04012345678901" : "missing-" + index).toList();
        ReadDppIdsResponse defaultPage = operations.readIdsByProductIds(new ReadDppIdsRequest(products, null, null));

        assertEquals(List.of(passport.getDppHeader().getDigitalProductPassportId()),
                defaultPage.getDppIdentifiers());
        assertEquals("50", defaultPage.getNextCursor());

        ReadDppIdsResponse nextPage = operations.readIdsByProductIds(
                new ReadDppIdsRequest(List.of("missing", "04012345678901", "missing-again"), 1, "1"));
        assertEquals(List.of(passport.getDppHeader().getDigitalProductPassportId()), nextPage.getDppIdentifiers());
        assertEquals("2", nextPage.getNextCursor());
    }

    @Test
    void queryValidationPreservesDateAndProductErrorCodes() {
        RepoApiException invalidDate = assertThrows(RepoApiException.class,
                () -> operations.readVersionByDppIdAndDate("missing", "not-an-instant", DppRepresentation.FULL));
        assertEquals(DppStatusCode.ClientErrorBadRequest, invalidDate.statusCode());
        assertEquals("INVALID_DATE", invalidDate.errorCode());

        RepoApiException missingVersion = assertThrows(RepoApiException.class,
                () -> operations.readVersionByDppIdAndDate("missing", createdAt.toString(), DppRepresentation.FULL));
        assertEquals("DPP_VERSION_NOT_FOUND", missingVersion.errorCode());

        RepoApiException missingProduct = assertThrows(RepoApiException.class,
                () -> operations.readByProductId("missing-product", DppRepresentation.COMPRESSED));
        assertEquals("PRODUCT_NOT_FOUND", missingProduct.errorCode());
    }

    @Test
    void pointInTimeQueryAndLifecycleEventsRetainStoredSnapshots() {
        assertEquals(converter.represent(passport, DppRepresentation.FULL),
                operations.readVersionByDppIdAndDate(passport.getDppHeader().getDigitalProductPassportId(),
                        createdAt.toString(), DppRepresentation.FULL));
        assertEquals(DppLifecycleEventType.DPP_CREATED, operations.readEvents(
                passport.getDppHeader().getDigitalProductPassportId()).get(0).eventType());
    }

    @Test
    void dataElementReadUsesTheSelectedRepresentation() {
        String dppId = passport.getDppHeader().getDigitalProductPassportId();

        var full = operations.readDataElement(dppId, "$.elements[5].elements[7]", DppRepresentation.FULL);
        var compressed = operations.readDataElement(dppId, "$.elements[5].elements[7]",
                DppRepresentation.COMPRESSED);

        assertEquals("SingleValuedDataElement", full.path("objectType").asText());
        assertEquals("brand", full.path("elementId").asText());
        assertEquals("Cir4Fun Platform Bed", full.path("value").asText());
        assertEquals("Cir4Fun Platform Bed", compressed.asText());
        org.junit.jupiter.api.Assertions.assertFalse(compressed.has("objectType"));
    }

    @Test
    void disabledEventQueryRetainsNotImplementedError() {
        DppQueryOperations disabled = new DppQueryOperations(backend, converter,
                new DppElementPathService(), false);

        RepoApiException error = assertThrows(RepoApiException.class,
                () -> disabled.readEvents(passport.getDppHeader().getDigitalProductPassportId()));

        assertEquals(DppStatusCode.ServerNotImplemented, error.statusCode());
        assertEquals("EVENTS_DISABLED", error.errorCode());
    }
}
