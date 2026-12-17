package demo.producer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import demo.producer.support.DemoDppFactory;
import dpp.repo.client.HttpDppRepoClient;
import dpp.repo.payloads.DppRepresentation;
import dppsdk.dpp4fun.model.Dpp4Fun;
import dppsdk.dpp4fun.transport.Dpp4FunJsonCodec;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Executable, token-safe happy/negative-path demonstration for the local secure-demo stack. */
final class SecurityDemoRunner {
    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
    private final ObjectMapper mapper = new ObjectMapper();

    void run() {
        URI repoEndpoint = requireLocalHttpUri(env("DPP_SECURITY_REPO_URL", "http://localhost:8080"));
        URI tokenEndpoint = requireLocalHttpUri(env("DPP_SECURITY_TOKEN_URL", "http://localhost:8180/realms/cir4fun/protocol/openid-connect/token"));
        String repo = repoEndpoint.toString().replaceAll("/$", "");
        String reader = token(tokenEndpoint, "dpp-reader", env("DPP_DEMO_READER_SECRET", "demo-only-reader-secret"));
        String editor = token(tokenEndpoint, "dpp-editor", env("DPP_DEMO_EDITOR_SECRET", "demo-only-editor-secret"));
        String foreign = token(tokenEndpoint, "foreign-reader", env("DPP_DEMO_FOREIGN_SECRET", "demo-only-foreign-secret"));
        String recycler = token(tokenEndpoint, "dpp-recycler", env("DPP_DEMO_RECYCLER_SECRET", "demo-only-recycler-secret"));

        HttpResponse<String> noToken = send("GET", repo + "/v1/dpps/49192c87-20c8-4b6f-88de-48b56ca4c211", null, null);
        requireStatus("anonymous public projection", noToken, 200);
        require(!noToken.body().contains("\"elements\""), "anonymous read returns only the public projection");
        requireStatus("invalid-token denial", send("GET", repo + "/v1/dpps/49192c87-20c8-4b6f-88de-48b56ca4c211", "invalid-token", null), 401);
        requireStatus("cross-organization denial", send("GET", repo + "/v1/dpps/49192c87-20c8-4b6f-88de-48b56ca4c211", foreign, null), 404);

        HttpDppRepoClient readerClient = new HttpDppRepoClient(repo, () -> Optional.of(reader));
        require(readerClient.readDppById("49192c87-20c8-4b6f-88de-48b56ca4c211", DppRepresentation.FULL)
                .getPayload().path("elements").isArray(), "authorized FULL read");
        require(readerClient.readDppById("49192c87-20c8-4b6f-88de-48b56ca4c211", DppRepresentation.COMPRESSED)
                .getPayload().path("nameplate").isObject(), "authorized COMPRESSED read");
        JsonNode recyclerView = new HttpDppRepoClient(repo, () -> Optional.of(recycler))
                .readDppById("49192c87-20c8-4b6f-88de-48b56ca4c211", DppRepresentation.COMPRESSED).getPayload();
        require(recyclerView.path("nameplate").has("brand") && recyclerView.path("nameplate").size() == 1
                && recyclerView.path("characteristics").isMissingNode(), "recycler reads only its granted fields");

        Dpp4Fun sample = new DemoDppFactory().createValidBedDpp();
        var header = sample.getHeader().toBuilder().digitalProductPassportId(UUID.randomUUID().toString())
                .uniqueProductIdentifier(uniqueGtin14()).lastUpdated(Instant.now()).build();
        Dpp4Fun created = sample.toBuilder().header(header).build();
        try {
            JsonNode createJson = mapper.readTree(new Dpp4FunJsonCodec().toExpandedJson(created));
            HttpDppRepoClient editorClient = new HttpDppRepoClient(repo, () -> Optional.of(editor));
            String dppId = editorClient.createDpp(createJson, DppRepresentation.FULL).getDigitalProductPassportId();
            require(dppId != null && !dppId.isBlank(), "authorized create");
            ObjectNode change = targetedBrandUpdate(createJson, "Secure demo updated brand");
            editorClient.updateDataElement(dppId, DemoDppFactory.BRAND_PATH, change, DppRepresentation.FULL);
            var updated = editorClient.readDppById(dppId, DppRepresentation.COMPRESSED).getPayload();
            require("Secure demo updated brand".equals(updated.path("nameplate").path("brand").asText()),
                    "persisted targeted update");

            requireStatus("Reader whole-document PATCH denial",
                    send("PATCH", repo + "/v1/dpps/" + dppId, reader, "{}"), 403);
            requireStatus("Reader DELETE denial", send("DELETE", repo + "/v1/dpps/" + dppId, reader, null), 403);

            JsonNode wholeUpdate = createJson.deepCopy();
            ((ObjectNode) wholeUpdate.path("elements").path(1).path("elements").path(5))
                    .put("value", "Secure demo full update");
            editorClient.updateDppById(dppId, wholeUpdate, DppRepresentation.FULL);
            var wholeUpdated = editorClient.readDppById(dppId, DppRepresentation.COMPRESSED).getPayload();
            require("Secure demo full update".equals(wholeUpdated.path("nameplate").path("brand").asText()),
                    "persisted whole-document update");

            requireStatus("owning organization mutation denial",
                    send("PATCH", repo + "/v1/dpps/" + dppId, editor,
                            "{\"economicOperatorId\":\"urn:example:operator:unauthorized\"}"), 400);
            var afterRejectedMutation = editorClient.readDppById(dppId, DppRepresentation.FULL).getPayload();
            require("urn:example:operator:cir4fun".equals(afterRejectedMutation.path("economicOperatorId").asText()),
                    "owning organization remains unchanged after rejected mutation");

            requireStatus("Editor soft delete", send("DELETE", repo + "/v1/dpps/" + dppId, editor, null), 204);
            requireStatus("deleted passport concealment", send("GET", repo + "/v1/dpps/" + dppId, reader, null), 404);
        } catch (Exception exception) {
            throw new IllegalStateException("Secure demo journey failed without exposing credentials", exception);
        }
        System.out.println("Security demo passed: public disclosure, FULL/COMPRESSED reads, field-filtered recycler read, create, targeted and whole updates, role denials, ownership protection, soft delete, and foreign-resource concealment.");
    }

    static ObjectNode targetedBrandUpdate(JsonNode canonical, String newValue) {
        JsonNode current = canonical.path("elements").path(1).path("elements").path(5);
        if (!"brand".equals(current.path("elementId").asText())
                || !"SingleValuedDataElement".equals(current.path("objectType").asText())
                || !current.path("value").isTextual()) {
            throw new IllegalArgumentException("Created DPP did not contain the expected brand leaf");
        }
        ObjectNode change = current.deepCopy();
        change.put("value", newValue);
        return change;
    }

    static URI requireLocalHttpUri(String value) {
        try {
            URI uri = URI.create(value);
            String host = uri.getHost();
            boolean loopbackHost = host != null && (host.equalsIgnoreCase("localhost")
                    || host.equals("127.0.0.1") || host.equals("[::1]") || host.equals("::1"));
            if (!uri.isAbsolute() || uri.isOpaque() || !"http".equalsIgnoreCase(uri.getScheme())
                    || !loopbackHost || uri.getPort() < 1 || uri.getPort() > 65535
                    || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
                throw new IllegalArgumentException("Security demo endpoints must be explicit loopback HTTP URLs without credentials, queries, or fragments");
            }
            return uri;
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Invalid local security demo endpoint", exception);
        }
    }

    private String token(URI endpoint, String clientId, String secret) {
        try {
            String body = "grant_type=client_credentials&client_id=" + form(clientId) + "&client_secret=" + form(secret);
            HttpRequest request = HttpRequest.newBuilder(endpoint).header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new IllegalStateException("Token endpoint rejected local demo credentials");
            JsonNode value = mapper.readTree(response.body()).path("access_token");
            if (!value.isTextual() || value.asText().isBlank()) throw new IllegalStateException("Token endpoint returned no access token");
            return value.asText();
        } catch (Exception exception) {
            throw new IllegalStateException("Could not acquire disposable demo credentials", exception);
        }
    }

    private HttpResponse<String> send(String method, String url, String token, String body) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url));
            if (token != null) builder.header("Authorization", "Bearer " + token);
            if (body == null) builder.method(method, HttpRequest.BodyPublishers.noBody());
            else builder.header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(body));
            return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        } catch (Exception exception) {
            throw new IllegalStateException("Local security endpoint request failed", exception);
        }
    }
    private void requireStatus(String label, HttpResponse<String> response, int expected) {
        require(response.statusCode() == expected, label + " expected HTTP " + expected + " but received " + response.statusCode());
    }
    private void require(boolean condition, String label) { if (!condition) throw new IllegalStateException("Security demo failed: " + label); }
    private String uniqueGtin14() {
        String body = String.format("%013d", Math.floorMod(System.currentTimeMillis(), 1_000_000_000_000L));
        int sum = 0;
        for (int i = body.length() - 1, weight = 3; i >= 0; i--, weight = 4 - weight) sum += (body.charAt(i) - '0') * weight;
        return body + ((10 - sum % 10) % 10);
    }
    private String form(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
    private String env(String name, String fallback) { return System.getenv().getOrDefault(name, fallback); }
}
