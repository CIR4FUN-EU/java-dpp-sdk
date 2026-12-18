package dpp.registry.client;

import dpp.registry.payloads.RegisterDppRequest;
import dpp.registry.payloads.RegisterDppResponse;
import dpp.registry.payloads.RegistryRecord;

import java.util.List;
import java.util.Optional;

/**
 * Public client interface for registry registration.
 */
public interface DppRegistryClient {
    RegisterDppResponse postNewDppToRegistry(RegisterDppRequest request);

    /** Lists DPP IDs registered in the metadata-only mock registry. */
    default List<String> readDppList() {
        throw new UnsupportedOperationException("Registry listing is not supported by this client implementation");
    }

    /** Reads a metadata-only mock registry record by registry record ID; empty when the registry answers 404. */
    default Optional<RegistryRecord> readDppByRegistryId(String registryId) {
        throw new UnsupportedOperationException("Registry lookup is not supported by this client implementation");
    }

    /** Reads a metadata-only mock registry record by DPP ID; empty when the registry answers 404. */
    default Optional<RegistryRecord> readDppByDppId(String dppId) {
        throw new UnsupportedOperationException("Registry lookup is not supported by this client implementation");
    }
}
