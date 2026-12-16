package demo.producer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import demo.producer.support.DemoDppFactory;
import dppsdk.dpp4fun.transport.Dpp4FunJsonCodec;
import java.net.URI;
import org.junit.jupiter.api.Test;

class SecurityDemoRunnerTest {
    @Test
    void permitsOnlyLoopbackHttpEndpoints() {
        assertEquals("http://localhost:8180/token", SecurityDemoRunner.requireLocalHttpUri("http://localhost:8180/token").toString());
        assertEquals("http://127.0.0.1:8080", SecurityDemoRunner.requireLocalHttpUri("http://127.0.0.1:8080").toString());
        assertEquals("http://[::1]:8080", SecurityDemoRunner.requireLocalHttpUri("http://[::1]:8080").toString());

        assertThrows(IllegalArgumentException.class, () -> SecurityDemoRunner.requireLocalHttpUri("https://localhost:8180/token"));
        assertThrows(IllegalArgumentException.class, () -> SecurityDemoRunner.requireLocalHttpUri("http://example.com:8080"));
        assertThrows(IllegalArgumentException.class, () -> SecurityDemoRunner.requireLocalHttpUri("http://localhost.evil.example:8080"));
        assertThrows(IllegalArgumentException.class, () -> SecurityDemoRunner.requireLocalHttpUri("http://user:secret@localhost:8080"));
        assertThrows(IllegalArgumentException.class, () -> SecurityDemoRunner.requireLocalHttpUri("http://localhost:8080/path?token=secret"));
    }

    @Test
    void rejectsMalformedEndpointUris() {
        assertThrows(IllegalArgumentException.class, () -> SecurityDemoRunner.requireLocalHttpUri("not a URI"));
        assertThrows(IllegalArgumentException.class, () -> SecurityDemoRunner.requireLocalHttpUri("http://localhost"));
    }

    @Test
    void configuredBrandPathSelectsTheCreatedCanonicalBrandLeaf() throws Exception {
        JsonNode canonical = new ObjectMapper().readTree(
                new Dpp4FunJsonCodec().toExpandedJson(new DemoDppFactory().createValidBedDpp()));

        JsonNode brand = canonical.path("elements").path(1).path("elements").path(5);
        assertEquals("brand", brand.path("elementId").asText());
        assertEquals("SingleValuedDataElement", brand.path("objectType").asText());
    }

    @Test
    void safeUpdatePayloadUsesCreatedCanonicalLeafWithoutReadingTheDisabledRawRoute() throws Exception {
        JsonNode canonical = new ObjectMapper().readTree(
                new Dpp4FunJsonCodec().toExpandedJson(new DemoDppFactory().createValidBedDpp()));

        JsonNode update = SecurityDemoRunner.targetedBrandUpdate(canonical, "updated synthetic brand");

        assertEquals("brand", update.path("elementId").asText());
        assertEquals("updated synthetic brand", update.path("value").asText());
        assertEquals("Cir4Fun", canonical.path("elements").path(1).path("elements").path(5)
                .path("value").asText());
    }
}
