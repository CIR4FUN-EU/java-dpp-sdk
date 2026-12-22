package dpp.repository.security;
import dpp.repository.api.response.*;
import dpp.repository.api.error.*;
import dpp.repository.api.tracing.*;
import dpp.repository.api.openapi.*;
import dpp.repository.service.*;
import dpp.repository.repository.*;
import dpp.repository.repository.impl.memory.*;
import dpp.repository.repository.impl.postgres.*;
import dpp.repository.profile.*;
import dpp.repository.security.*;
import dpp.repository.config.*;
import dpp.repository.bootstrap.*;
import dpp.repository.error.*;

import static org.junit.jupiter.api.Assertions.*;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

class JwtSecurityConfigurationTest {
    private static final String ISSUER = "http://localhost/realms/test";
    private RSAKey signingKey;
    private HttpServer jwksServer;
    private JwtDecoder decoder;
    private MockEnvironment secureDemoEnvironment;

    @BeforeEach
    void startJwks() throws Exception {
        signingKey = new RSAKeyGenerator(2048).keyID("test-key").generate();
        jwksServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String jwks = new JWKSet(signingKey.toPublicJWK()).toString();
        jwksServer.createContext("/jwks", exchange -> {
            byte[] bytes = jwks.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        jwksServer.start();
        String jwkSetUri = "http://127.0.0.1:" + jwksServer.getAddress().getPort() + "/jwks";
        secureDemoEnvironment = new MockEnvironment();
        secureDemoEnvironment.setActiveProfiles("secure-demo");
        decoder = new SecurityConfiguration().repositoryJwtDecoder(ISSUER, jwkSetUri,
                "dpp-repository", "typ", "Bearer", java.util.List.of("RS256"), true, secureDemoEnvironment);
    }

    @AfterEach
    void stopJwks() { if (jwksServer != null) jwksServer.stop(0); }

    @Test
    void acceptsOnlyConfiguredIssuerAudienceTimePurposeSignatureAndAlgorithm() throws Exception {
        String valid = token(signingKey, ISSUER, "dpp-repository", Instant.now().plusSeconds(90), "Bearer", JWSAlgorithm.RS256);
        assertEquals(ISSUER, decoder.decode(valid).getIssuer().toString());
        assertRejected(token(signingKey, "http://localhost/other", "dpp-repository", Instant.now().plusSeconds(90), "Bearer", JWSAlgorithm.RS256));
        assertRejected(token(signingKey, ISSUER, "other-api", Instant.now().plusSeconds(90), "Bearer", JWSAlgorithm.RS256));
        assertRejected(token(signingKey, ISSUER, "dpp-repository", Instant.now().minusSeconds(90), "Bearer", JWSAlgorithm.RS256));
        assertRejected(token(signingKey, ISSUER, "dpp-repository", Instant.now().plusSeconds(90), "ID", JWSAlgorithm.RS256));
        assertRejected(token(signingKey, ISSUER, "dpp-repository", Instant.now().plusSeconds(90), "Bearer", JWSAlgorithm.RS512));
        RSAKey wrongKey = new RSAKeyGenerator(2048).keyID("test-key").generate();
        assertRejected(token(wrongKey, ISSUER, "dpp-repository", Instant.now().plusSeconds(90), "Bearer", JWSAlgorithm.RS256));
    }

    @Test
    void audienceMustContainTheConfiguredNonemptyString() {
        String expected = "dpp-repository";
        assertTrue(SecurityConfiguration.matchesAudience(expected, expected));
        assertTrue(SecurityConfiguration.matchesAudience(java.util.List.of("other-api", expected), expected));
        assertFalse(SecurityConfiguration.matchesAudience(null, expected));
        assertFalse(SecurityConfiguration.matchesAudience("", expected));
        assertFalse(SecurityConfiguration.matchesAudience(java.util.List.of(), expected));
        assertFalse(SecurityConfiguration.matchesAudience(java.util.List.of("other-api"), expected));
        assertFalse(SecurityConfiguration.matchesAudience(java.util.List.of(expected, 42), expected));
        assertFalse(SecurityConfiguration.matchesAudience(java.util.List.of(expected, " "), expected));
        assertFalse(SecurityConfiguration.matchesAudience(java.util.Map.of("aud", expected), expected));
    }

    @Test
    void rejectsTokensWithoutAnExpirationTime() throws Exception {
        assertRejected(tokenWithoutExpiration(signingKey, ISSUER, "dpp-repository", "Bearer"));
    }

    @Test
    void invalidHttpTrustConfigurationIsRejectedAtStartup() {
        SecurityConfiguration config = new SecurityConfiguration();
        assertThrows(IllegalStateException.class,
                () -> config.repositoryJwtDecoder("https://issuer.example", "http://remote.example/jwks",
                        "dpp-repository", "typ", "Bearer", java.util.List.of("RS256"), false, secureDemoEnvironment));
        assertThrows(IllegalStateException.class,
                () -> config.repositoryJwtDecoder("http://public.example", "http://localhost/jwks",
                        "dpp-repository", "typ", "Bearer", java.util.List.of("RS256"), true, secureDemoEnvironment));
    }

    @Test
    void rejectsLoopbackHttpTrustOutsideSecureDemoProfile() {
        SecurityConfiguration config = new SecurityConfiguration();
        assertThrows(IllegalStateException.class,
                () -> config.repositoryJwtDecoder("http://localhost/realms/test",
                        "http://127.0.0.1:8080/jwks", "dpp-repository", "typ", "Bearer", java.util.List.of("RS256"), true,
                        new MockEnvironment()));
    }

    @Test
    void purposeCheckIsOptionalForProvidersWithoutAPurposeClaim() throws Exception {
        String jwkSetUri = "http://127.0.0.1:" + jwksServer.getAddress().getPort() + "/jwks";
        JwtDecoder neutral = new SecurityConfiguration().repositoryJwtDecoder(ISSUER, jwkSetUri,
                "dpp-repository", "", "", java.util.List.of("RS256", "RS512"), true, secureDemoEnvironment);
        assertEquals("subject", neutral.decode(token(signingKey, ISSUER, "dpp-repository",
                Instant.now().plusSeconds(90), "ID", JWSAlgorithm.RS512)).getSubject());
        SecurityConfiguration config = new SecurityConfiguration();
        assertThrows(IllegalStateException.class, () -> config.repositoryJwtDecoder(ISSUER, jwkSetUri,
                "dpp-repository", "typ", "", java.util.List.of("RS256"), true, secureDemoEnvironment));
        assertThrows(IllegalStateException.class, () -> config.repositoryJwtDecoder(ISSUER, jwkSetUri,
                "dpp-repository", "", "", java.util.List.of("NONE"), true, secureDemoEnvironment));
    }

    private void assertRejected(String token) { assertThrows(JwtException.class, () -> decoder.decode(token)); }

    private static String token(RSAKey key, String issuer, String audience, Instant expiresAt,
            String purpose, JWSAlgorithm algorithm) throws Exception {
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(issuer).subject("subject")
                .audience(audience).issueTime(Date.from(now.minusSeconds(1))).notBeforeTime(Date.from(now.minusSeconds(2)))
                .expirationTime(Date.from(expiresAt)).claim("typ", purpose).build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(algorithm).keyID("test-key").type(JOSEObjectType.JWT).build(), claims);
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    private static String tokenWithoutExpiration(RSAKey key, String issuer, String audience, String purpose)
            throws Exception {
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(issuer).subject("subject")
                .audience(audience).issueTime(Date.from(now.minusSeconds(1))).notBeforeTime(Date.from(now.minusSeconds(2)))
                .claim("typ", purpose).build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key")
                .type(JOSEObjectType.JWT).build(), claims);
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }
}
