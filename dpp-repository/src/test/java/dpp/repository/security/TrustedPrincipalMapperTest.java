package dpp.repository.security;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import dppsdk.auth.ActorRole;

class TrustedPrincipalMapperTest {
    private static final String ISSUER = "https://issuer.example";

    @Test
    void readsRolesAndOrganizationsFromConfiguredClaimsOfAnyProvider() {
        var keycloak = new TrustedPrincipalMapper(ISSUER, "realm_access.roles", "organization");
        var actor = keycloak.map(jwt(Map.of("realm_access", Map.of("roles",
                List.of("MANUFACTURER", "offline_access", "RECYCLER")), "organization", "org-a")));
        assertEquals(Set.of(ActorRole.MANUFACTURER, ActorRole.RECYCLER), actor.roles());
        assertEquals(Set.of("org-a"), actor.organizations());
        assertEquals("subject-1", actor.subject());

        var auth0 = new TrustedPrincipalMapper(ISSUER, "https://dpp.example/roles", "https://dpp.example/orgs");
        var namespaced = auth0.map(jwt(Map.of("https://dpp.example/roles", "MAIN_DPP_SERVICE_PROVIDER",
                "https://dpp.example/orgs", List.of("org-a", "org-b"))));
        assertEquals(Set.of(ActorRole.MAIN_DPP_SERVICE_PROVIDER), namespaced.roles());
        assertEquals(Set.of("org-a", "org-b"), namespaced.organizations());

        var entra = new TrustedPrincipalMapper(ISSUER, "roles", "organization");
        assertEquals(Set.of(), entra.map(jwt(Map.of("roles", List.of("MARKET_SURVEILLANCE_AUTHORITY")))).organizations());
    }

    @Test
    void tokensWithoutAKnownRoleOrFromAnotherIssuerAreNotMapped() {
        var mapper = new TrustedPrincipalMapper(ISSUER, "roles", "organization");
        assertNull(mapper.map(jwt(Map.of("roles", List.of("EDITOR", "admin")))));
        assertNull(mapper.map(jwt(Map.of("roles", 42))));
        assertNull(mapper.map(jwt(Map.of())));
        assertNull(mapper.map(Jwt.withTokenValue("t").header("alg", "RS256").issuer("https://other.example")
                .subject("s").claim("roles", List.of("MANUFACTURER")).build()));
        assertThrows(IllegalStateException.class, () -> new TrustedPrincipalMapper(ISSUER, " ", "organization"));
    }

    private static Jwt jwt(Map<String, Object> claims) {
        return Jwt.withTokenValue("token").header("alg", "RS256").issuer(ISSUER).subject("subject-1")
                .issuedAt(Instant.now()).claims(values -> values.putAll(claims)).build();
    }
}
