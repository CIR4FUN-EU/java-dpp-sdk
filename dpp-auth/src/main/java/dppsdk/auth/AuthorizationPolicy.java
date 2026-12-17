package dppsdk.auth;

import java.util.Map;
import java.util.Set;

/** Immutable, validated access policy. Instances are created by {@link AuthorizationPolicyLoader}. */
public final class AuthorizationPolicy {
    private final String policyId;
    private final String policyVersion;
    private final String semanticProfileId;
    private final String semanticProfileVersion;
    private final Set<String> publicHeaderPaths;
    private final Set<String> publicSemanticPaths;
    private final Map<ActorRole, RoleGrant> roles;

    AuthorizationPolicy(String policyId, String policyVersion, String semanticProfileId, String semanticProfileVersion,
            Set<String> publicHeaderPaths, Set<String> publicSemanticPaths, Map<ActorRole, RoleGrant> roles) {
        this.policyId = policyId;
        this.policyVersion = policyVersion;
        this.semanticProfileId = semanticProfileId;
        this.semanticProfileVersion = semanticProfileVersion;
        this.publicHeaderPaths = Set.copyOf(publicHeaderPaths);
        this.publicSemanticPaths = Set.copyOf(publicSemanticPaths);
        this.roles = Map.copyOf(roles);
    }

    public String policyId() { return policyId; }
    public String policyVersion() { return policyVersion; }
    public String semanticProfileId() { return semanticProfileId; }
    public String semanticProfileVersion() { return semanticProfileVersion; }
    public Set<String> publicHeaderPaths() { return publicHeaderPaths; }
    public Set<String> publicSemanticPaths() { return publicSemanticPaths; }
    /** Grants per role; a role without an entry has no access. */
    public Map<ActorRole, RoleGrant> roles() { return roles; }

    boolean matches(SemanticProfileContext context) {
        return context != null && semanticProfileId.equals(context.profileId())
                && semanticProfileVersion.equals(context.profileVersion());
    }
}
