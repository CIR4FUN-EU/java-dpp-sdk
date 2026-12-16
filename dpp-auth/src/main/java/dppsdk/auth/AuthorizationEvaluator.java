package dppsdk.auth;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/** Combines the policy grants of an actor's roles for a passport, using trusted actor values only. */
public final class AuthorizationEvaluator {
    /** Returns the field access the actor holds on the resource; {@link AccessGrant#NONE} when no role covers it. */
    public AccessGrant evaluate(TrustedAuthorizationContext actor, AuthorizationResource resource, AuthorizationPolicy policy) {
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(resource, "resource");
        Objects.requireNonNull(policy, "policy");
        Set<String> read = new HashSet<>(), write = new HashSet<>(), ownerRead = new HashSet<>(), ownerWrite = new HashSet<>();
        boolean owned = actor.organizations().contains(resource.organization());
        for (ActorRole role : actor.roles()) {
            RoleGrant grant = policy.roles().get(role);
            if (grant == null) continue;
            boolean own = grant.scope() == AccessScope.OWN_ORGANIZATION;
            if (own && !owned) continue;
            read.addAll(grant.read());
            write.addAll(grant.write());
            if (own) {
                ownerRead.addAll(grant.read());
                ownerWrite.addAll(grant.write());
            }
        }
        return new AccessGrant(read, write, ownerRead, ownerWrite);
    }

    /**
     * Preflight before decoding a proposed passport: only owning roles with a write grant can create. The final
     * check is {@link FieldAccess#covers} of the decoded passport against {@link AccessGrant#ownerWrite()}.
     */
    public boolean mayCreate(TrustedAuthorizationContext actor, AuthorizationPolicy policy) {
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(policy, "policy");
        return actor.roles().stream().map(policy.roles()::get).filter(Objects::nonNull)
                .anyMatch(grant -> grant.scope() == AccessScope.OWN_ORGANIZATION && !grant.write().isEmpty());
    }

    /**
     * Organizations whose passports the actor may enumerate (list and batch lookups). Only owning roles with read
     * access enumerate, so roles scoped to {@link AccessScope#ANY} cannot list the whole repository. Empty means denied.
     */
    public Set<String> lookupOrganizations(TrustedAuthorizationContext actor, AuthorizationPolicy policy) {
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(policy, "policy");
        boolean owningReader = actor.roles().stream().map(policy.roles()::get).filter(Objects::nonNull)
                .anyMatch(grant -> grant.scope() == AccessScope.OWN_ORGANIZATION && !grant.read().isEmpty());
        return owningReader ? actor.organizations() : Set.of();
    }
}
