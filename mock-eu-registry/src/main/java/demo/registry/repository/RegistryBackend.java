package demo.registry.repository;
import dpp.registry.payloads.RegistryRecord;
import demo.registry.api.response.*;
import demo.registry.api.error.*;
import demo.registry.api.tracing.*;
import demo.registry.api.openapi.*;
import demo.registry.service.*;
import demo.registry.repository.*;
import demo.registry.repository.impl.memory.*;
import demo.registry.repository.impl.postgres.*;
import demo.registry.config.*;
import demo.registry.bootstrap.*;
import demo.registry.error.*;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Local mock-registry storage seam used only inside {@code mock-eu-registry}.
 *
 * <p>This is not an SDK-wide persistence API.</p>
 */
public interface RegistryBackend {

    RegistryRecord create(
            String productIdentifier,
            String dppIdentifier,
            String operatorIdentifier,
            String repoUrl,
            Instant now
    );

    Optional<RegistryRecord> findByRegistryId(String registryId);

    Optional<RegistryRecord> findByDppId(String dppId);

    boolean existsByDppId(String dppId);

    List<String> findAllRegisteredDppIds();

    void seed(
            String registryIdentifier,
            String productIdentifier,
            String dppIdentifier,
            String operatorIdentifier,
            String repoUrl,
            Instant now
    );

}
