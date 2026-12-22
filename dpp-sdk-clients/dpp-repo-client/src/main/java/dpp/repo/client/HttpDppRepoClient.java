package dpp.repo.client;

import dpp.api.payloads.DppStatusCode;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import dpp.api.client.internal.HttpSupport;
import dpp.repo.payloads.CreateDppResponse;
import dpp.repo.payloads.DeleteDppResponse;
import dpp.api.payloads.DppApiResponse;
import dpp.repo.payloads.DppRepresentation;
import dpp.repo.payloads.ReadDppIdsRequest;
import dpp.repo.payloads.ReadDppIdsResponse;

/**
 * Java {@link HttpClient}-based implementation of the repository client.
 */
public class HttpDppRepoClient implements DppRepoClient {
    private static final String API_PREFIX = "/v1";
    private static final String DPPS_PATH = API_PREFIX + "/dpps";
    private static final String DPPS_BY_PRODUCT_ID_PATH = API_PREFIX + "/dppsByProductId/";
    private static final String DPPS_BY_ID_AND_DATE_PATH = API_PREFIX + "/dppsByIdAndDate/";
    private static final String DPPS_BY_PRODUCT_IDS_PATH = API_PREFIX + "/dppsByProductIds";
    private static final String INTERNAL_DPPS_PATH = "/internal/dpps";

    private final String baseUrl;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final Supplier<Optional<String>> bearerTokenSupplier;

    public HttpDppRepoClient(String baseUrl) {
        this(baseUrl, Optional::<String>empty);
    }

    /** Creates a repository client with an optional caller-managed bearer token supplier. */
    public HttpDppRepoClient(String baseUrl, Supplier<Optional<String>> bearerTokenSupplier) {
        this.baseUrl = HttpSupport.normalizeBaseUrl(baseUrl);
        this.bearerTokenSupplier = Objects.requireNonNull(bearerTokenSupplier, "bearerTokenSupplier");
        this.objectMapper = HttpSupport.buildObjectMapper();
        this.httpClient = HttpSupport.buildHttpClient();
    }

    @Override
    public CreateDppResponse createDpp(JsonNode dpp) {
        return createDpp(dpp, DppRepresentation.COMPRESSED);
    }

    @Override
    public CreateDppResponse createDpp(JsonNode dpp, DppRepresentation representation) {
        DppRepresentation selected = selected(representation);
        String body = HttpSupport.serializeJson(objectMapper, Objects.requireNonNull(dpp, "dpp must not be null"));
        DppApiResponse<JsonNode> response = sendForApiResponse("POST", DPPS_PATH + selected.querySuffix(), Optional.of(body));
        JsonNode payload = response.getPayload();
        CreateDppResponse result = new CreateDppResponse();
        result.setStatusCode(response.getStatusCode());
        result.setMessage(response.getMessage());
        if (payload == null || payload.isNull()) return result;
        if (!payload.isObject()) throw HttpSupport.missingRequiredResponseField("payload");
        if (payload.hasNonNull("digitalProductPassportId")) {
            HttpSupport.requireTextField(payload, "digitalProductPassportId", "payload.digitalProductPassportId");
        } else if (payload.hasNonNull("dppId")) {
            HttpSupport.requireTextField(payload, "dppId", "payload.dppId");
        }
        CreateDppResponse payloadResult = HttpSupport.deserializeJson(objectMapper, payload, CreateDppResponse.class);
        result.setDigitalProductPassportId(payloadResult.getDigitalProductPassportId());
        return result;
    }

    @Override
    public DppApiResponse<JsonNode> readDppById(String dppId, DppRepresentation representation) {
        return readDppById(dppId, representation, true);
    }

    @Override
    public DppApiResponse<JsonNode> readDppById(String dppId, DppRepresentation representation,
            boolean includeAuthorization) {
        return optionalDppResponse("GET", dppPath(dppId) + selected(representation).querySuffix(), Optional.empty(),
                includeAuthorization);
    }

    @Override
    public DppApiResponse<JsonNode> readDppList() {
        return optionalDppResponse("GET", INTERNAL_DPPS_PATH, Optional.empty());
    }

    @Override
    public DppApiResponse<JsonNode> readDppEvents(String dppId) {
        return optionalDppResponse("GET", INTERNAL_DPPS_PATH + "/" + HttpSupport.encodePathSegment(dppId)
                + "/events", Optional.empty());
    }

    @Override
    public DppApiResponse<JsonNode> readDppByProductId(String productId, DppRepresentation representation) {
        return optionalDppResponse("GET", DPPS_BY_PRODUCT_ID_PATH + HttpSupport.encodePathSegment(productId)
                + selected(representation).querySuffix(), Optional.empty());
    }

    @Override
    public JsonNode readPublicDisclosure(String dppId) {
        JsonNode disclosure = sendForApiResponse("GET", dppPath(dppId), Optional.empty(), false).getPayload();
        if (disclosure == null || !disclosure.isObject()) {
            throw HttpSupport.missingRequiredResponseField("payload");
        }
        return disclosure;
    }

    @Override
    public DppApiResponse<JsonNode> readDppVersionByIdAndDate(String dppId, Instant date, DppRepresentation representation) {
        String path = DPPS_BY_ID_AND_DATE_PATH + HttpSupport.encodePathSegment(dppId)
                + "?date=" + HttpSupport.encodeQueryParam(Objects.requireNonNull(date, "date").toString());
        if (selected(representation) == DppRepresentation.FULL) path += "&representation=full";
        return optionalDppResponse("GET", path, Optional.empty());
    }

    @Override
    public DppApiResponse<JsonNode> updateDppById(String dppId, JsonNode partialDpp, DppRepresentation representation) {
        String body = HttpSupport.serializeJson(objectMapper, Objects.requireNonNull(partialDpp, "partialDpp"));
        return optionalDppResponse("PATCH", dppPath(dppId) + selected(representation).querySuffix(), Optional.of(body));
    }

    @Override
    public DppApiResponse<JsonNode> readDataElement(String dppId, String elementIdPath, DppRepresentation representation) {
        return requiredPayloadResponse("GET", dataElementPath(dppId, elementIdPath)
                + selected(representation).querySuffix(), Optional.empty());
    }

    @Override
    public DppApiResponse<JsonNode> updateDataElement(String dppId, String elementIdPath, JsonNode dataElement,
            DppRepresentation representation) {
        String body = HttpSupport.serializeJson(objectMapper, Objects.requireNonNull(dataElement, "dataElement"));
        return requiredPayloadResponse("PATCH", dataElementPath(dppId, elementIdPath)
                + selected(representation).querySuffix(), Optional.of(body));
    }

    private static DppRepresentation selected(DppRepresentation representation) {
        return representation == null ? DppRepresentation.COMPRESSED : representation;
    }

    private DppApiResponse<JsonNode> optionalDppResponse(String method, String path, Optional<String> body) {
        return sendForApiResponse(method, path, body);
    }

    private DppApiResponse<JsonNode> optionalDppResponse(String method, String path, Optional<String> body,
            boolean includeAuthorization) {
        return sendForApiResponse(method, path, body, includeAuthorization);
    }

    private DppApiResponse<JsonNode> requiredPayloadResponse(String method, String path, Optional<String> body) {
        DppApiResponse<JsonNode> response = sendForApiResponse(method, path, body);
        HttpSupport.requirePayload(response);
        return response;
    }

    @Override
    public DppApiResponse<JsonNode> readDppById(String dppId) {
        return readDppById(dppId, DppRepresentation.COMPRESSED);
    }

    @Override
    public DppApiResponse<JsonNode> readDppByProductId(String productId) {
        return readDppByProductId(productId, DppRepresentation.COMPRESSED);
    }

    @Override
    public DppApiResponse<JsonNode> readDppVersionByIdAndDate(String dppId, Instant date) {
        return readDppVersionByIdAndDate(dppId, date, DppRepresentation.COMPRESSED);
    }

    @Override
    public ReadDppIdsResponse readDppIdsByProductIds(List<String> productIds, Integer limit, String cursor) {
        ReadDppIdsRequest requestBody = new ReadDppIdsRequest(productIds, limit, cursor);
        String body = HttpSupport.serializeJson(objectMapper, requestBody);
        DppApiResponse<JsonNode> response = sendForApiResponse("POST", DPPS_BY_PRODUCT_IDS_PATH, Optional.of(body));
        JsonNode payload = response.getPayload();
        HttpSupport.requireField(payload, "dppIdentifiers", "payload.dppIdentifiers");
        ReadDppIdsResponse result = HttpSupport.deserializeJson(objectMapper, payload, ReadDppIdsResponse.class);
        result.setStatusCode(response.getStatusCode());
        result.setMessage(response.getMessage());
        return result;
    }

    @Override
    public DppApiResponse<JsonNode> updateDppById(String dppId, JsonNode partialDpp) {
        return updateDppById(dppId, partialDpp, DppRepresentation.COMPRESSED);
    }

    @Override
    public DeleteDppResponse deleteDppById(String dppId) {
        DppApiResponse<JsonNode> response = sendForApiResponse("DELETE", dppPath(dppId), Optional.empty());
        return new DeleteDppResponse(response.getStatusCode(), response.getMessage());
    }

    @Override
    public DppApiResponse<JsonNode> readDataElement(String dppId, String elementIdPath) {
        return readDataElement(dppId, elementIdPath, DppRepresentation.COMPRESSED);
    }

    @Override
    public DppApiResponse<JsonNode> updateDataElement(String dppId, String elementIdPath, JsonNode dataElement) {
        return updateDataElement(dppId, elementIdPath, dataElement, DppRepresentation.COMPRESSED);
    }

    private DppApiResponse<JsonNode> sendForApiResponse(String method, String path, Optional<String> body) {
        return sendForApiResponse(method, path, body, true);
    }

    private DppApiResponse<JsonNode> sendForApiResponse(String method, String path, Optional<String> body,
            boolean includeAuthorization) {
        HttpResponse<String> response = send(method, path, body, includeAuthorization);
        HttpSupport.requireSuccess(response, objectMapper);
        if (response.statusCode() == 204) {
            DppApiResponse<JsonNode> noContent = new DppApiResponse<>();
            noContent.setStatusCode(dpp.api.payloads.DppStatusCode.SuccessNoContent);
            return noContent;
        }
        DppApiResponse<JsonNode> apiResponse = HttpSupport.parseApiResponse(objectMapper, response.body());
        HttpSupport.requireApiSuccess(apiResponse, response.body());
        return apiResponse;
    }

    private HttpResponse<String> send(String method, String path, Optional<String> body) {
        return send(method, path, body, true);
    }

    private HttpResponse<String> send(String method, String path, Optional<String> body, boolean includeAuthorization) {
        Optional<String> token = includeAuthorization
                ? Objects.requireNonNull(bearerTokenSupplier.get(), "bearer token supplier result")
                : Optional.empty();
        token.ifPresent(value -> {
            if (value.isBlank() || value.chars().anyMatch(Character::isWhitespace))
                throw new IllegalArgumentException("Bearer token must be a non-blank compact token");
        });
        HttpRequest request = HttpSupport.jsonRequest(HttpSupport.resolve(baseUrl, path), method, body,
                includeAuthorization ? token : Optional.empty());
        return HttpSupport.send(httpClient, request);
    }

    private static String dppPath(String dppId) {
        return DPPS_PATH + "/" + HttpSupport.encodePathSegment(dppId);
    }

    private static String dataElementPath(String dppId, String elementIdPath) {
        String path = Objects.requireNonNull(elementIdPath, "elementIdPath must not be null");
        if (path.isBlank()) {
            throw new IllegalArgumentException("elementIdPath must not be blank");
        }
        return dppPath(dppId) + "/elements/" + HttpSupport.encodePathSegment(path);
    }
}
