package dpp.repository.repository.impl.memory;
import dppsdk.core.lifecycle.DppLifecycleEventRecord;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Test-only access to in-memory persistence state used by service tests. */
public final class InMemoryDppStoreTestAccess {
    private InMemoryDppStoreTestAccess() { }
    public static void clear(InMemoryDppStore store) { store.clear(); }
    public static List<DppVersionRecord> versionsForProduct(InMemoryDppStore store, String productId) {
        return store.versionsForProduct(productId);
    }
    public static List<DppLifecycleEventRecord> eventsFor(InMemoryDppStore store, String dppId) {
        return store.eventsFor(dppId);
    }
    public static void create(InMemoryDppStore store, String dppId, String productId, String json, Instant now) {
        store.create(dppId, productId, "urn:test:operator", json, now);
    }
    public static StoredDppRecord softDelete(InMemoryDppStore store, String dppId, Instant now, long version) {
        return store.softDelete(dppId, now, version);
    }
    public static Optional<DppVersionRecord> findVersionByDppIdAndDate(InMemoryDppStore store, String dppId, Instant at) {
        return store.findVersionByDppIdAndDate(dppId, at);
    }
}
