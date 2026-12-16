package dpp.registry.client;

import dpp.registry.payloads.RegisterDppRequest;
import dpp.registry.payloads.RegisterDppResponse;
import com.fasterxml.jackson.databind.JsonNode;
import dpp.registry.payloads.DppApiResponse;

/**
 * Public client interface for registry registration.
 */
public interface DppRegistryClient {
    RegisterDppResponse postNewDppToRegistry(RegisterDppRequest request);

    /** Lists DPP IDs registered in the metadata-only mock registry. */
    default DppApiResponse<JsonNode> readDppList() {
        throw new UnsupportedOperationException("Registry listing is not supported by this client implementation");
    }

    /** Reads metadata-only mock registry record by registry record ID. */
    default DppApiResponse<JsonNode> readDppByRegistryId(String registryId) {
        throw new UnsupportedOperationException("Registry lookup is not supported by this client implementation");
    }

    /** Reads metadata-only mock registry record by DPP ID. */
    default DppApiResponse<JsonNode> readDppByDppId(String dppId) {
        throw new UnsupportedOperationException("Registry lookup is not supported by this client implementation");
    }
}
