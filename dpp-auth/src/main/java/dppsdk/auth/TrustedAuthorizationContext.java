package dppsdk.auth;

import java.util.Set;

/**
 * Server-trusted actor values supplied after authentication and claim mapping.
 * This type deliberately contains no JWT or token-claim parsing logic. Organizations may be empty for actors,
 * such as authorities, whose roles are scoped to {@link AccessScope#ANY}.
 */
public record TrustedAuthorizationContext(String issuer, String subject, Set<String> organizations, Set<ActorRole> roles) {
    public TrustedAuthorizationContext {
        if (issuer == null || issuer.isBlank() || subject == null || subject.isBlank()
                || organizations == null || roles == null || roles.isEmpty()) {
            throw new IllegalArgumentException("Trusted access context is incomplete");
        }
        organizations = Set.copyOf(organizations);
        roles = Set.copyOf(roles);
        if (organizations.stream().anyMatch(String::isBlank)) {
            throw new IllegalArgumentException("Trusted organizations must not be blank");
        }
    }
}
