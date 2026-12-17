package dpp.registry.payloads;

import java.time.Instant;

/**
 * One registry entry: which repository serves a DPP. Returned by the registry lookup endpoints
 * and stored by the registry backends.
 */
public record RegistryRecord(
        String registryIdentifier,
        String dppIdentifier,
        String productIdentifier,
        String operatorIdentifier,
        String repoUrl,
        Instant registeredAt,
        Instant lastUpdatedAt
) {
}
