package dpp.repository.testsupport;

import java.util.List;
import java.util.Map;

/**
 * Role and organization claims that test identities carry in their access tokens. Roles appear both in the default
 * {@code roles} claim and in Keycloak's {@code realm_access.roles}, which the secure-demo profile reads.
 */
public final class TestActors {
    public static final String HOME = "urn:example:operator:cir4fun";
    public static final String FOREIGN = "urn:example:operator:foreign";

    private TestActors() {
    }

    /** Claims for a test client; unknown clients get only {@code azp} and therefore no actor role. */
    public static Map<String, Object> claims(String clientId) {
        return switch (clientId) {
            case "dpp-manufacturer" -> actor(clientId, HOME, "MANUFACTURER");
            case "dpp-distributor" -> actor(clientId, HOME, "DISTRIBUTOR");
            case "dpp-authorized-representative" -> actor(clientId, HOME, "AUTHORIZED_REPRESENTATIVE");
            case "foreign-manufacturer" -> actor(clientId, FOREIGN, "MANUFACTURER");
            case "foreign-distributor" -> actor(clientId, FOREIGN, "DISTRIBUTOR");
            case "multi-manufacturer" -> actor(clientId, List.of(HOME, FOREIGN), "MANUFACTURER");
            case "dpp-repairer" -> actor(clientId, null, "PROFESSIONAL_REPAIRER");
            case "dpp-recycler" -> actor(clientId, null, "RECYCLER");
            case "dpp-market-surveillance" -> actor(clientId, null, "MARKET_SURVEILLANCE_AUTHORITY");
            default -> Map.of("azp", clientId);
        };
    }

    private static Map<String, Object> actor(String clientId, Object organization, String role) {
        Map<String, Object> claims = new java.util.HashMap<>(Map.of("azp", clientId, "roles", List.of(role),
                "realm_access", Map.of("roles", List.of(role))));
        if (organization != null) claims.put("organization", organization);
        return claims;
    }
}
