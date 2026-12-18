package dpp.repository.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.sun.net.httpserver.HttpServer;
import dpp.repository.bootstrap.PostmanSeedData;
import dpp.repository.repository.DppRepoBackend;
import dpp.repository.repository.impl.memory.InMemoryDppStore;
import dpp.repository.repository.impl.memory.InMemoryDppStoreTestAccess;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.util.UriComponentsBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.profiles.active=secure-demo",
        "server.address=127.0.0.1",
        "dpp.repo.profile=dpp4fun",
        "dpp.repo.backend=memory",
        "dpp.repo.events.enabled=true",
        "dpp.repo.security.mode=secured",
        "dpp.repo.security.audience=dpp-repository",
        "dpp.repo.security.local-demo=true",
        "dpp.repo.security.policy=classpath:security/repository-read-test-policy.json",
})
class RepositoryBearerAuthenticationTest {
    private static final String AUDIENCE = "dpp-repository";
    private static final String DPP_ID = PostmanSeedData.DPP_ID;
    private static final String READ_PATH = "/v1/dpps/" + DPP_ID;
    private static final String PATCH_BODY = """
            {"elementId":"brand","objectType":"SingleValuedDataElement","value":"Denied authentication update"}
            """;
    private static HttpServer jwksServer;
    private static RSAKey trustedKey;
    private static String issuer;

    @LocalServerPort private int port;
    @Autowired private ObjectMapper json;
    @Autowired private DppRepoBackend backend;
    @Autowired private InMemoryDppStore store;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @DynamicPropertySource
    static void startIssuer(DynamicPropertyRegistry properties) throws Exception {
        trustedKey = new RSAKeyGenerator(2048).keyID("repository-test-key").generate();
        jwksServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        issuer = "http://127.0.0.1:" + jwksServer.getAddress().getPort();
        byte[] keySet = new JWKSet(trustedKey.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
        jwksServer.createContext("/jwks", exchange -> {
            try (exchange) {
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, keySet.length);
                exchange.getResponseBody().write(keySet);
            }
        });
        jwksServer.start();
        properties.add("dpp.repo.security.issuer", () -> issuer);
        properties.add("dpp.repo.security.jwk-set-uri", () -> issuer + "/jwks");
    }

    @AfterAll
    static void stopIssuer() {
        if (jwksServer != null) jwksServer.stop(0);
    }

    @Test
    void validAudienceGetsCompleteReadOnTheSameUrlThatReturnsTheAnonymousProjection() throws Exception {
        var anonymousRead = send("GET", path(READ_PATH), null, null);
        assertEquals(200, anonymousRead.statusCode());
        assertEquals("Cir4Fun", json.readTree(anonymousRead.body()).at("/payload/data/nameplate/brand").asText());
        assertEquals(true, json.readTree(anonymousRead.body()).at("/payload/data/nameplate/serialNumber").isMissingNode());
        var unsupportedAuthorization = http.send(HttpRequest.newBuilder(path(READ_PATH))
                        .header("Authorization", "Basic dGVzdA==").GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(401, unsupportedAuthorization.statusCode());

        var fullRead = send("GET", UriComponentsBuilder.fromUri(path(READ_PATH))
                .queryParam("representation", "full").build(true).toUri(), signedBearer(Fixture.VALID), null);
        assertEquals(200, fullRead.statusCode());
        assertEquals(DPP_ID, json.readTree(fullRead.body()).at("/payload/digitalProductPassportId").asText());
        assertFalse(json.readTree(fullRead.body()).at("/payload/data").isObject());
        assertTrue(json.readTree(fullRead.body()).at("/payload/elements").isArray());
        var compressedRead = send("GET", UriComponentsBuilder.fromUri(path(READ_PATH))
                .queryParam("representation", "compressed").build(true).toUri(),
                signedBearer(Fixture.VALID), null);
        assertEquals(200, compressedRead.statusCode());
        assertEquals(DPP_ID, json.readTree(compressedRead.body()).at("/payload/digitalProductPassportId").asText());
        assertEquals("Cir4Fun", json.readTree(compressedRead.body()).at("/payload/nameplate/brand").asText());
        assertFalse(json.readTree(compressedRead.body()).at("/payload/elements").isArray());
        var disclosure = send("GET", path(READ_PATH), null, null);
        assertEquals(200, disclosure.statusCode());
        assertEquals("Cir4Fun", json.readTree(disclosure.body()).at("/payload/data/nameplate/brand").asText());
    }

    @Test
    void emptyAndMalformedPresentedAuthorizationCannotFallBackToPublicDisclosure() throws Exception {
        for (String authorization : List.of("", "Bearer", "Malformed value")) {
            var response = sendWithAuthorization(path(READ_PATH), authorization);
            assertEquals(401, response.statusCode(), "Authorization: " + authorization);
            assertFalse(response.body().contains("Cir4Fun"), "restricted projection leaked for " + authorization);
        }
    }

    @Test
    void sameOwnerRoleWithoutPolicyGrantIsConcealedAndDoesNotFallBackToPublicDisclosure() throws Exception {
        var response = send("GET", path(READ_PATH), signedBearer(Fixture.VALID, "dpp-distributor"), null);
        assertEquals(404, response.statusCode());
        assertFalse(response.body().contains("Cir4Fun"));
        assertFalse(json.readTree(response.body()).at("/payload/data").isObject());
    }

    @Test
    void foreignOrganizationBearerIsConcealedWithoutProjectionFallback() throws Exception {
        var response = send("GET", path(READ_PATH), signedBearer(Fixture.VALID, "foreign-manufacturer"), null);
        assertEquals(404, response.statusCode());
        assertFalse(response.body().contains("Cir4Fun"));
        assertFalse(json.readTree(response.body()).at("/payload/data").isObject());
    }

    @Test
    void securedModeRejectsAnonymousAndInvalidBearerOnEveryProtectedBusinessRoute() throws Exception {
        var stored = backend.findCurrentSnapshotByDppId(DPP_ID).orElseThrow().dpp();
        String productId = stored.getDppHeader().getUniqueProductIdentifier();
        URI element = UriComponentsBuilder.fromUri(path(READ_PATH)).pathSegment("elements", "{selector}")
                .queryParam("representation", "full").encode()
                .buildAndExpand(PostmanSeedData.BRAND_PATH).toUri();
        URI history = UriComponentsBuilder.fromUri(path("/v1/dppsByIdAndDate/" + DPP_ID))
                .queryParam("date", Instant.now().plusSeconds(60)).encode().build().toUri();
        String batchBody = "{\"productIdentifiers\":[\"" + productId + "\"],\"limit\":10}";
        List<RouteProbe> protectedRoutes = List.of(
                new RouteProbe("POST", path("/v1/dpps"), "not-json"),
                new RouteProbe("PATCH", path(READ_PATH), "{\"dppStatus\":\"retired\"}"),
                new RouteProbe("DELETE", path(READ_PATH), null),
                new RouteProbe("GET", element, null),
                new RouteProbe("PATCH", element, "{\"elementId\":\"brand\",\"value\":\"Unauthorized\"}"),
                new RouteProbe("GET", path("/v1/dppsByProductId/" + productId), null),
                new RouteProbe("GET", history, null),
                new RouteProbe("POST", path("/v1/dppsByProductIds"), batchBody),
                new RouteProbe("GET", path("/internal/dpps"), null),
                new RouteProbe("GET", path("/internal/dpps/" + DPP_ID + "/events"), null));

        for (RouteProbe route : protectedRoutes) {
            assertEquals(401, send(route.method(), route.uri(), null, route.body()).statusCode(),
                    "anonymous " + route.method() + " " + route.uri());
            assertEquals(401, send(route.method(), route.uri(), signedBearer(Fixture.WRONG_AUDIENCE), route.body())
                    .statusCode(), "invalid bearer " + route.method() + " " + route.uri());
        }

        var publicDisclosure = path(READ_PATH);
        assertEquals(200, send("GET", publicDisclosure, null, null).statusCode(), "anonymous public disclosure");
        assertEquals(401, send("GET", publicDisclosure, signedBearer(Fixture.WRONG_AUDIENCE), null).statusCode(),
                "invalid bearer public disclosure");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Fixture.class, names = "VALID", mode = EnumSource.Mode.EXCLUDE)
    void invalidAuthenticationDeniesReadDisclosureAndMutationWithoutSideEffects(Fixture fixture) throws Exception {
        var before = backend.findCurrentSnapshotByDppId(DPP_ID).orElseThrow();
        var product = before.dpp().getDppHeader().getUniqueProductIdentifier();
        var revisions = List.copyOf(InMemoryDppStoreTestAccess.versionsForProduct(store, product));
        var events = List.copyOf(backend.findEventsByDppId(DPP_ID));

        String bearer = signedBearer(fixture);
        assertEquals(401, send("GET", path(READ_PATH), bearer, null).statusCode(), "canonical read");
        assertEquals(401, send("GET", path(READ_PATH), bearer, null).statusCode(), "public disclosure");
        URI update = UriComponentsBuilder.fromUri(path(READ_PATH)).pathSegment("elements", "{selector}")
                .queryParam("representation", "full").encode()
                .buildAndExpand(PostmanSeedData.BRAND_PATH).toUri();
        assertEquals(401, send("PATCH", update, bearer, PATCH_BODY).statusCode(), "targeted update");

        assertEquals(before, backend.findCurrentSnapshotByDppId(DPP_ID).orElseThrow());
        assertEquals(revisions, InMemoryDppStoreTestAccess.versionsForProduct(store, product));
        assertEquals(events, backend.findEventsByDppId(DPP_ID));
    }

    private String signedBearer(Fixture fixture) throws Exception {
        return signedBearer(fixture, "dpp-manufacturer");
    }

    private String signedBearer(Fixture fixture, String clientId) throws Exception {
        Instant now = Instant.now();
        var claims = json.createObjectNode();
        claims.put("iss", fixture == Fixture.WRONG_ISSUER ? issuer + "/other" : issuer);
        claims.put("sub", "repository-test-subject");
        dpp.repository.testsupport.TestActors.claims(clientId).forEach((name, value) -> claims.set(name, json.valueToTree(value)));
        claims.put("typ", "Bearer");
        claims.put("iat", now.minusSeconds(300).getEpochSecond());
        claims.put("exp", (fixture == Fixture.EXPIRED ? now.minusSeconds(180) : now.plusSeconds(120)).getEpochSecond());
        switch (fixture) {
            case MISSING_AUDIENCE -> { }
            case EMPTY_AUDIENCE -> claims.putArray("aud");
            case MALFORMED_AUDIENCE -> claims.putObject("aud").put("value", AUDIENCE);
            case WRONG_AUDIENCE -> claims.putArray("aud").add("different-api");
            default -> claims.putArray("aud").add(AUDIENCE);
        }
        var signer = fixture == Fixture.WRONG_SIGNATURE ? new RSAKeyGenerator(2048).generate() : trustedKey;
        var bearer = new JWSObject(new JWSHeader.Builder(JWSAlgorithm.RS256)
                .type(JOSEObjectType.JWT).keyID(trustedKey.getKeyID()).build(), new Payload(claims.toString()));
        bearer.sign(new RSASSASigner(signer));
        return bearer.serialize();
    }

    private URI path(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private HttpResponse<String> sendWithAuthorization(URI uri, String authorization) throws Exception {
        var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10))
                .header("Authorization", authorization).GET().build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> send(String method, URI uri, String bearer, String body) throws Exception {
        var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10));
        if (bearer != null) request.header("Authorization", "Bearer " + bearer);
        if (body != null) request.header("Content-Type", "application/json");
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body));
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private enum Fixture {
        VALID, MISSING_AUDIENCE, EMPTY_AUDIENCE, MALFORMED_AUDIENCE,
        WRONG_AUDIENCE, WRONG_SIGNATURE, WRONG_ISSUER, EXPIRED
    }

    private record RouteProbe(String method, URI uri, String body) { }
}
