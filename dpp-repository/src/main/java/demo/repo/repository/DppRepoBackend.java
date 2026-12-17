package demo.repo.repository;
import dppsdk.core.lifecycle.DppLifecycleEventRecord;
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
