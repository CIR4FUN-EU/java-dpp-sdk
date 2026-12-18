package dpp.registry.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dpp.api.client.exception.DppApiClientException;
import dpp.api.client.exception.DppHttpClientException;
import dpp.api.client.exception.DppMappingClientException;
import dpp.api.client.internal.HttpSupport;
import dpp.api.payloads.DppApiResponse;
import dpp.registry.payloads.RegisterDppRequest;
import dpp.registry.payloads.RegisterDppResponse;
import dpp.registry.payloads.RegistryRecord;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Java {@link HttpClient}-based implementation of the registry registration client.
 */
public class HttpDppRegistryClient implements DppRegistryClient {
    private static final String REGISTER_PATH = "/v1/registerDPP";
    private static final String INTERNAL_DPPS_PATH = "/internal/dpps";

    private final String baseUrl;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public HttpDppRegistryClient(String baseUrl) {
        this(baseUrl, HttpSupport.buildObjectMapper(), HttpSupport.buildHttpClient());
    }

    public HttpDppRegistryClient(String baseUrl, ObjectMapper objectMapper) {
        this(baseUrl, objectMapper, HttpSupport.buildHttpClient());
    }

    HttpDppRegistryClient(
            String baseUrl,
            ObjectMapper objectMapper,
            HttpClient httpClient
    ) {
        this.baseUrl = HttpSupport.normalizeBaseUrl(baseUrl);
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient must not be null");
    }

    @Override
    public RegisterDppResponse postNewDppToRegistry(RegisterDppRequest request) {
        if (request == null) {
            throw new DppMappingClientException(
                    "DPP registry request could not be mapped before request",
                    new IllegalArgumentException("request must not be null")
            );
        }
        String body = HttpSupport.serializeJson(objectMapper, request);
        DppApiResponse<JsonNode> response = sendForApiResponse("POST", REGISTER_PATH, Optional.of(body));
        JsonNode payload = response.getPayload();
        RegisterDppResponse result = new RegisterDppResponse();
        result.setStatusCode(response.getStatusCode());
        result.setMessage(response.getMessage());
        if (payload == null || payload.isNull()) return result;
        if (!payload.isObject()) throw HttpSupport.missingRequiredResponseField("payload");
        validateRegistrationIdIfPresent(payload);
        RegisterDppResponse payloadResult = HttpSupport.deserializeJson(objectMapper, payload, RegisterDppResponse.class);
        result.setRegistrationId(payloadResult.getRegistrationId());
        return result;
    }

    @Override
    public Optional<RegistryRecord> readDppByRegistryId(String registryId) {
        return readRecord(INTERNAL_DPPS_PATH + "/" + HttpSupport.encodePathSegment(registryId));
    }

    @Override
    public List<String> readDppList() {
        JsonNode payload = HttpSupport.requirePayload(sendForApiResponse("GET", INTERNAL_DPPS_PATH, Optional.empty()));
        if (!payload.isArray()) throw HttpSupport.missingRequiredResponseField("payload");
        return List.of(HttpSupport.deserializeJson(objectMapper, payload, String[].class));
    }

    @Override
    public Optional<RegistryRecord> readDppByDppId(String dppId) {
        return readRecord(INTERNAL_DPPS_PATH + "/by-dpp-id/" + HttpSupport.encodePathSegment(dppId));
    }

    private Optional<RegistryRecord> readRecord(String path) {
        DppApiResponse<JsonNode> response;
        try {
            response = sendForApiResponse("GET", path, Optional.empty());
        } catch (DppApiClientException exception) {
            if (exception.httpStatus() == 404) return Optional.empty();
            throw exception;
        } catch (DppHttpClientException exception) {
            if (exception.statusCode() == 404) return Optional.empty();
            throw exception;
        }
        JsonNode payload = HttpSupport.requirePayload(response);
        return Optional.of(HttpSupport.deserializeJson(objectMapper, payload, RegistryRecord.class));
    }

    private static void validateRegistrationIdIfPresent(JsonNode payload) {
        if (payload.hasNonNull("registrationId")) {
            HttpSupport.requireTextField(payload, "registrationId", "payload.registrationId");
            return;
        }
        if (payload.hasNonNull("registryIdentifier")) {
            HttpSupport.requireTextField(payload, "registryIdentifier", "payload.registryIdentifier");
        }
    }

    private DppApiResponse<JsonNode> sendForApiResponse(String method, String path, Optional<String> body) {
        HttpRequest request = HttpSupport.jsonRequest(HttpSupport.resolve(baseUrl, path), method, body);
        HttpResponse<String> response = HttpSupport.send(httpClient, request);
        HttpSupport.requireSuccess(response, objectMapper);
        DppApiResponse<JsonNode> apiResponse = HttpSupport.parseApiResponse(objectMapper, response.body());
        HttpSupport.requireApiSuccess(apiResponse, response.body());
        return apiResponse;
    }
}
