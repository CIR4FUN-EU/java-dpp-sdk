package dpp.registry.client;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dpp.api.client.exception.DppApiClientException;
import dpp.api.client.exception.DppMappingClientException;
import dpp.api.payloads.DppStatusCode;
import dpp.registry.payloads.RegisterDppRequest;
import dpp.registry.payloads.RegisterDppResponse;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpDppRegistryClientTest {
    @Test
    void registryListReadsGenericIdentifierEnvelope() throws IOException {
        try (TestServer server = TestServer.start()) {
            server.httpServer().createContext("/internal/dpps", exchange -> {
                assertEquals("GET", exchange.getRequestMethod());
                respond(exchange, 200,
                        "{\"statusCode\":\"Success\",\"payload\":[\"dpp-1\"],\"message\":[]}");
            });
            DppRegistryClient client = new HttpDppRegistryClient(server.baseUrl());

            assertEquals(java.util.List.of("dpp-1"), client.readDppList());
        }
    }

    @Test
    void registryLookupsUseEncodedInternalRoutesAndTypedRecords() throws IOException {
        try (TestServer server = TestServer.start()) {
            server.httpServer().createContext("/internal/dpps/", exchange -> {
                assertEquals("GET", exchange.getRequestMethod());
                String rawPath = exchange.getRequestURI().getRawPath();
                if (rawPath.equals("/internal/dpps/registry%2F1")) {
                    respond(exchange, 200,
                            "{\"statusCode\":\"Success\",\"payload\":{\"registryIdentifier\":\"registry/1\"},\"message\":[]}");
                } else {
                    assertEquals("/internal/dpps/by-dpp-id/dpp%2F1", rawPath);
                    respond(exchange, 200,
                            "{\"statusCode\":\"Success\",\"payload\":{\"dppIdentifier\":\"dpp/1\"},\"message\":[]}");
                }
            });
            DppRegistryClient client = new HttpDppRegistryClient(server.baseUrl());

            assertEquals("registry/1", client.readDppByRegistryId("registry/1").orElseThrow().registryIdentifier());
            assertEquals("dpp/1", client.readDppByDppId("dpp/1").orElseThrow().dppIdentifier());
        }
    }

    @Test
    void registryLookupReturnsEmptyOnNotFound() throws IOException {
        try (TestServer server = TestServer.start()) {
            server.httpServer().createContext("/internal/dpps/", exchange -> respond(exchange, 404,
                    exchange.getRequestURI().getPath().contains("by-dpp-id")
                            ? "{\"statusCode\":\"ClientErrorResourceNotFound\",\"message\":[]}"
                            : "not found"));
            DppRegistryClient client = new HttpDppRegistryClient(server.baseUrl());

            assertTrue(client.readDppByDppId("missing").isEmpty());
            assertTrue(client.readDppByRegistryId("missing").isEmpty());
        }
    }

    @Test
    void postNewDppToRegistryRejectsNullBeforeNetworkWithCause() throws IOException {
        try (TestServer server = TestServer.start()) {
            AtomicInteger hits = new AtomicInteger();
            server.httpServer().createContext("/v1/registerDPP", exchange -> {
                hits.incrementAndGet();
                respond(exchange, 500, "{}");
            });
            DppRegistryClient client = new HttpDppRegistryClient(server.baseUrl());

            DppMappingClientException ex = assertThrows(
                    DppMappingClientException.class,
                    () -> client.postNewDppToRegistry(null)
            );

            assertInstanceOf(IllegalArgumentException.class, ex.getCause());
            assertEquals("request must not be null", ex.getCause().getMessage());
            assertEquals(0, hits.get());
        }
    }

    @Test
    void postNewDppToRegistryUsesEn18222PathAndSupportedFieldNames() throws IOException {
        try (TestServer server = TestServer.start()) {
            AtomicInteger hits = new AtomicInteger();
            server.httpServer().createContext("/v1/registerDPP", exchange -> {
                hits.incrementAndGet();
                assertEquals("POST", exchange.getRequestMethod());
                assertEquals(
                        "{\"uniqueProductIdentifier\":\"product-1\",\"digitalProductPassportId\":\"dpp-1\",\"uniqueEconomicOperatorIdentifier\":\"operator-1\",\"dppApiEndpoint\":\"http://localhost:8082\"}",
                        requestBody(exchange)
                );
                respond(exchange, 201, "{\"statusCode\":\"SuccessCreated\",\"payload\":{\"registrationId\":\"registry-1\"},\"messages\":[]}");
            });

            DppRegistryClient client = new HttpDppRegistryClient(server.baseUrl());

            RegisterDppResponse response = client.postNewDppToRegistry(
                    new RegisterDppRequest("product-1", "dpp-1", "operator-1", "http://localhost:8082")
            );

            assertEquals("registry-1", response.getRegistrationId());
            assertEquals(DppStatusCode.SuccessCreated, response.getStatusCode());
            assertEquals(0, response.getMessage().size());
            assertEquals(1, hits.get());
        }
    }

    @Test
    void registryRequestSerializationDoesNotIncludeRemovedBackupFields() {
        try (TestServer server = TestServer.start()) {
            server.httpServer().createContext("/v1/registerDPP", exchange -> {
                String body = requestBody(exchange);
                assertFalse(body.contains("backupOperatorIdentifier"));
                assertFalse(body.contains("backupProviderIdentifier"));
                assertFalse(body.contains("backupProvider"));
                assertFalse(body.contains("backupId"));
                respond(exchange, 201, "{\"statusCode\":\"SuccessCreated\",\"payload\":{\"registrationId\":\"registry-1\"},\"messages\":[]}");
            });
            DppRegistryClient client = new HttpDppRegistryClient(server.baseUrl());

            RegisterDppResponse response = client.postNewDppToRegistry(
                    new RegisterDppRequest("product-1", "dpp-1", "operator-1", "http://localhost:8082")
            );

            assertEquals("registry-1", response.getRegistrationId());
        }
    }

    @Test
    void postNewDppToRegistryAcceptsAbsentOptionalRegistrationId() {
        try (TestServer server = TestServer.start()) {
            server.httpServer().createContext("/v1/registerDPP", exchange ->
                    respond(exchange, 201, "{\"statusCode\":\"SuccessCreated\",\"payload\":{},\"messages\":[]}"));
            DppRegistryClient client = new HttpDppRegistryClient(server.baseUrl());

            assertNull(client.postNewDppToRegistry(new RegisterDppRequest(
                    "product-1", "dpp-1", "operator-1", "http://localhost:8082")).getRegistrationId());
        }
    }

    @Test
    void postNewDppToRegistryAcceptsNullOptionalPayload() {
        try (TestServer server = TestServer.start()) {
            server.httpServer().createContext("/v1/registerDPP", exchange ->
                    respond(exchange, 201, "{\"statusCode\":\"SuccessCreated\",\"payload\":null}"));
            DppRegistryClient client = new HttpDppRegistryClient(server.baseUrl());

            assertNull(client.postNewDppToRegistry(new RegisterDppRequest(
                    "product-1", "dpp-1", "operator-1", "http://localhost:8082")).getRegistrationId());
        }
    }

    @Test
    void postNewDppToRegistryAcceptsLegacyRegistryIdentifierDuringTransition() {
        try (TestServer server = TestServer.start()) {
            server.httpServer().createContext("/v1/registerDPP", exchange ->
                    respond(exchange, 201, "{\"statusCode\":\"SuccessCreated\",\"payload\":{\"registryIdentifier\":\"registry-1\"},\"messages\":[]}"));
            DppRegistryClient client = new HttpDppRegistryClient(server.baseUrl());

            RegisterDppResponse response = client.postNewDppToRegistry(
                    new RegisterDppRequest("product-1", "dpp-1", "operator-1", "http://localhost:8082")
            );

            assertEquals("registry-1", response.getRegistrationId());
        }
    }

    @Test
    void wrapperApiErrorsExposeRegistryStatus() {
        try (TestServer server = TestServer.start()) {
            server.httpServer().createContext("/v1/registerDPP", exchange ->
                    respond(exchange, 409, "{\"statusCode\":\"ClientResourceConflict\",\"payload\":null,\"messages\":[{\"messageType\":\"Error\",\"text\":\"duplicate\"}]}"));
            DppRegistryClient client = new HttpDppRegistryClient(server.baseUrl());

            DppApiClientException ex = assertThrows(
                    DppApiClientException.class,
                    () -> client.postNewDppToRegistry(new RegisterDppRequest("product-1", "dpp-1", "operator-1", "http://localhost:8082"))
            );

            assertEquals(DppStatusCode.ClientResourceConflict, ex.statusCode());
            assertEquals(409, ex.httpStatus());
            assertEquals("duplicate", ex.message().get(0).getText());
            assertTrue(ex.rawResponseBody().contains("duplicate"));
        }
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static String requestBody(HttpExchange exchange) throws IOException {
        return new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    private static final class TestServer implements AutoCloseable {
        private final HttpServer server;
        private final ExecutorService executor;

        private TestServer(HttpServer server, ExecutorService executor) {
            this.server = server;
            this.executor = executor;
        }

        static TestServer start() {
            try {
                HttpServer httpServer = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
                ExecutorService executor = Executors.newCachedThreadPool();
                httpServer.setExecutor(executor);
                httpServer.start();
                return new TestServer(httpServer, executor);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }

        HttpServer httpServer() {
            return server;
        }

        String baseUrl() {
            return "http://localhost:" + server.getAddress().getPort();
        }

        @Override
        public void close() {
            server.stop(0);
            executor.shutdownNow();
        }
    }
}
