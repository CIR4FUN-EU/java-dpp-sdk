package demo.repo.service;
import dppsdk.core.lifecycle.DppLifecycleEventRecord;
import dppsdk.core.lifecycle.DppLifecycleEventType;

import demo.repo.repository.impl.memory.InMemoryDppStoreTestAccess;
import demo.repo.api.response.*;
import demo.repo.api.error.*;
import demo.repo.api.tracing.*;
import demo.repo.api.openapi.*;
import demo.repo.service.*;
import demo.repo.repository.*;
import demo.repo.repository.impl.memory.*;
import demo.repo.repository.impl.postgres.*;
import demo.repo.profile.*;
import demo.repo.security.*;
import demo.repo.config.*;
import demo.repo.bootstrap.*;
import demo.repo.error.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import demo.repo.testsupport.DemoDppFactory;
import demo.repo.profile.RepositoryProfiles;
import demo.repo.profile.RepositoryProfilesTestFactory;
import dpp.repo.payloads.DppRepresentation;
import dppsdk.core.model.DigitalProductPassport;
import dppsdk.core.transport.json.DppJsonCodec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DppMutationOperationsTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final DppJsonCodec codec = new DppJsonCodec();
    private final InMemoryDppStore store = new InMemoryDppStore();
    private final InMemoryDppRepoBackend backend = new InMemoryDppRepoBackend(store, codec, true);
    private final RepositoryProfiles profiles = RepositoryProfilesTestFactory.defaults();
    private final DppPayloadConverter converter = new DppPayloadConverter(codec, profiles, mapper);
    private final DppMutationOperations operations = new DppMutationOperations(backend, converter,
            new DppIdentifierExtractor(), new DppMergePatchService(), new DppElementPathService());
    private final DigitalProductPassport passport =
            new DemoDppFactory().createValidBedDpp().asDigitalProductPassport();
    private final Instant createdAt = Instant.parse("2026-01-01T00:00:00Z");

    @BeforeEach
    void clearState() {
        InMemoryDppStoreTestAccess.clear(store);
    }

    @Test
    void wholePatchNoOpAndChangedPatchPreserveVersionAndEventRules() throws Exception {
        String id = operations.create(codec.toExpandedJson(passport), DppRepresentation.FULL, createdAt)
                .getDigitalProductPassportId();
        assertEquals(1, InMemoryDppStoreTestAccess.versionsForProduct(store, "04012345678901").size());

        operations.updateById(id, "{}", DppRepresentation.FULL, createdAt.plusSeconds(1));
        assertEquals(1, InMemoryDppStoreTestAccess.versionsForProduct(store, "04012345678901").size());
        assertEquals(1, InMemoryDppStoreTestAccess.eventsFor(store, id).size());

        var updated = new DemoDppFactory().withBrand(new DemoDppFactory().createValidBedDpp(), "Updated brand")
                .asDigitalProductPassport();
        var patch = mapper.createObjectNode();
        patch.set("elements", mapper.readTree(codec.toExpandedJson(updated)).get("elements"));
        operations.updateById(id, mapper.writeValueAsString(patch), DppRepresentation.FULL, createdAt.plusSeconds(2));

        assertEquals(2, InMemoryDppStoreTestAccess.versionsForProduct(store, "04012345678901").size());
        assertEquals(List.of(DppLifecycleEventType.DPP_CREATED, DppLifecycleEventType.DPP_UPDATED),
                InMemoryDppStoreTestAccess.eventsFor(store, id).stream().map(DppLifecycleEventRecord::eventType).toList());
    }

    @Test
    void fineGrainedNoOpAndSoftDeletePreserveHistoryAndLifecycleEvents() throws Exception {
        String id = operations.create(codec.toExpandedJson(passport), DppRepresentation.FULL, createdAt)
                .getDigitalProductPassportId();
        CurrentDppSnapshot snapshot = backend.findCurrentSnapshotByDppId(id).orElseThrow();
        var currentTree = converter.toJsonNode(passport);
        var currentElement = new DppElementPathService().read(currentTree, DemoDppFactory.BRAND_PATH);

        operations.updateDataElement(snapshot, id, DemoDppFactory.BRAND_PATH, currentElement,
                DppRepresentation.FULL, null, createdAt.plusSeconds(1));
        assertEquals(1, InMemoryDppStoreTestAccess.versionsForProduct(store, "04012345678901").size());

        operations.deleteById(id, createdAt.plusSeconds(2));
        assertFalse(backend.findCurrentByDppId(id).isPresent());
        assertTrue(backend.findByDppIdAt(id, createdAt).isPresent());
        assertEquals(List.of(DppLifecycleEventType.DPP_CREATED, DppLifecycleEventType.DPP_DELETED),
                InMemoryDppStoreTestAccess.eventsFor(store, id).stream().map(DppLifecycleEventRecord::eventType).toList());
    }
}
