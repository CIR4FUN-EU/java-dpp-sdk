package dpp.repository.repository;
import dppsdk.core.lifecycle.DppLifecycleEventRecord;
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

import dppsdk.core.model.DigitalProductPassport;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Small demo-local backend seam used to keep HTTP/service behavior stable across memory and PostgreSQL storage.
 *
 * <p>This is not an SDK-wide abstraction.</p>
 */
public interface DppRepoBackend {

    void create(DigitalProductPassport dpp, Instant occurredAt);

    Optional<DigitalProductPassport> findCurrentByDppId(String dppId);

    Optional<CurrentDppSnapshot> findCurrentSnapshotByDppId(String dppId);

    boolean existsActiveByDppId(String dppId);

    boolean existsAnyByDppId(String dppId);

    Optional<DigitalProductPassport> findCurrentByProductId(String productId);

    Optional<DigitalProductPassport> findCurrentByProductId(String productId, String economicOperatorId);

    Optional<DigitalProductPassport> findByDppIdAt(String dppId, Instant timestamp);

    DppIdPage findActiveDppIdsByProductIds(List<String> productIds, int offset, int limit);

    List<String> findAllActiveDppIds();

    List<String> findAllActiveDppIds(String economicOperatorId);

    List<String> findActiveDppIdsByProductIds(List<String> productIds, String economicOperatorId);

    void appendVersion(DigitalProductPassport dpp, long expectedCurrentVersion, Instant occurredAt, String eventType,
                        Map<String, String> eventData);

    void softDelete(String dppId, long expectedCurrentVersion, Instant occurredAt);

    List<DppLifecycleEventRecord> findEventsByDppId(String dppId);

}
