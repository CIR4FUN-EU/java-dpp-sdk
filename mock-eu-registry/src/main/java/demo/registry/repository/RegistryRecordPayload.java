package demo.registry.repository;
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

public record RegistryRecordPayload(
        String registryIdentifier,
        String dppIdentifier,
        String productIdentifier,
        String operatorIdentifier,
        String repoUrl,
        Instant registeredAt,
        Instant lastUpdatedAt
) {
}
