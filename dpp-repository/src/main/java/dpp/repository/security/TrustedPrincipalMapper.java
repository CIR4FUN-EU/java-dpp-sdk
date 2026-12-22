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

import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.oauth2.jwt.Jwt;

import dppsdk.auth.ActorRole;
import dppsdk.auth.TrustedAuthorizationContext;

/**
 * Maps a verified access token to trusted actor values using configurable claim locations, so any OAuth 2.0
 * provider can supply EN 18239 roles and organizations. A claim location is a claim name, or a dot-separated
 * path into nested claims such as Keycloak's {@code realm_access.roles}. Role values that are not
 * {@link ActorRole} names are ignored.
 */
public final class TrustedPrincipalMapper {
    private final String trustedIssuer;
    private final String rolesClaim;
    private final String organizationClaim;

    public TrustedPrincipalMapper(String trustedIssuer, String rolesClaim, String organizationClaim) {
        if (trustedIssuer == null || trustedIssuer.isBlank() || rolesClaim == null || rolesClaim.isBlank()
                || organizationClaim == null || organizationClaim.isBlank())
            throw new IllegalStateException("Trusted issuer, roles claim and organization claim are required");
        this.trustedIssuer = trustedIssuer;
        this.rolesClaim = rolesClaim;
        this.organizationClaim = organizationClaim;
    }

    /** Returns {@code null} when the token is from another issuer or carries no known actor role. */
    public TrustedAuthorizationContext map(Jwt jwt) {
        if (jwt == null || jwt.getIssuer() == null || !trustedIssuer.equals(jwt.getIssuer().toString())) return null;
        Set<ActorRole> roles = EnumSet.noneOf(ActorRole.class);
        for (String value : values(jwt, rolesClaim)) {
            Arrays.stream(ActorRole.values()).filter(role -> role.name().equals(value)).forEach(roles::add);
        }
        String subject = jwt.getSubject() == null || jwt.getSubject().isBlank()
                ? jwt.getClaimAsString("azp") : jwt.getSubject();
        if (roles.isEmpty() || subject == null || subject.isBlank()) return null;
        return new TrustedAuthorizationContext(trustedIssuer, subject, values(jwt, organizationClaim), roles);
    }

    static Set<String> values(Jwt jwt, String location) {
        Object value = jwt.getClaims().containsKey(location) ? jwt.getClaims().get(location) : nested(jwt, location);
        if (value instanceof String text) return text.isBlank() ? Set.of() : Set.of(text);
        if (!(value instanceof Collection<?> items)) return Set.of();
        return items.stream().filter(String.class::isInstance).map(String.class::cast)
                .filter(text -> !text.isBlank()).collect(Collectors.toUnmodifiableSet());
    }

    private static Object nested(Jwt jwt, String path) {
        Object value = jwt.getClaims();
        for (String segment : List.of(path.split("\\."))) {
            value = value instanceof Map<?, ?> map ? map.get(segment) : null;
        }
        return value;
    }
}
