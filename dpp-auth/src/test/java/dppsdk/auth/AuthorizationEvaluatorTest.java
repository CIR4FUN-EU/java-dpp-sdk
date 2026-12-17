package dppsdk.auth;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Set;

import org.junit.jupiter.api.Test;

class AuthorizationEvaluatorTest {
    private final AuthorizationPolicy policy = AuthorizationPolicyLoader.load(
            AuthorizationPolicyLoaderTest.policy(), AuthorizationPolicyLoaderTest.CONTEXT);
    private final AuthorizationEvaluator evaluator = new AuthorizationEvaluator();
    private final AuthorizationResource owned = new AuthorizationResource("dpp-a", "org-a");
    private final AuthorizationResource foreign = new AuthorizationResource("dpp-b", "org-b");

    @Test
    void ownOrganizationRolesCoverOnlyTheActorsOrganizations() {
        var manufacturer = actor(Set.of("org-a", "org-c"), ActorRole.MANUFACTURER);

        AccessGrant own = evaluator.evaluate(manufacturer, owned, policy);
        assertTrue(own.canRead() && own.canDelete() && own.canReadEvents());
        assertEquals(Set.of("*", "header.dppStatus"), own.write());
        assertEquals(AccessGrant.NONE, evaluator.evaluate(manufacturer, foreign, policy));
        assertEquals(Set.of("org-a", "org-c"), evaluator.lookupOrganizations(manufacturer, policy));
    }

    @Test
    void anyScopedRolesCoverEveryPassportButNeverOwnOrEnumerate() {
        var recycler = actor(Set.of(), ActorRole.RECYCLER);

        AccessGrant grant = evaluator.evaluate(recycler, foreign, policy);
        assertEquals(Set.of("nameplate.brand", "materials.*.name"), grant.read());
        assertTrue(grant.canRead());
        assertFalse(grant.canDelete() || grant.canReadEvents());
        assertTrue(grant.ownerWrite().isEmpty());
        assertEquals(Set.of(), evaluator.lookupOrganizations(recycler, policy));
    }

    @Test
    void grantsCombineAcrossRolesWhoseScopeCoversThePassport() {
        var actor = actor(Set.of("org-a"), ActorRole.MANUFACTURER, ActorRole.PROFESSIONAL_REPAIRER);

        AccessGrant foreignGrant = evaluator.evaluate(actor, foreign, policy);
        assertEquals(Set.of("nameplate"), foreignGrant.read());
        assertEquals(Set.of("nameplate.brand"), foreignGrant.write());
        assertFalse(foreignGrant.canDelete());
        assertEquals(Set.of("*", "nameplate"), evaluator.evaluate(actor, owned, policy).read());
    }

    @Test
    void createPreflightAndWholeDocumentRestriction() {
        assertTrue(evaluator.mayCreate(actor(Set.of("org-a"), ActorRole.MANUFACTURER), policy));
        assertFalse(evaluator.mayCreate(actor(Set.of("org-a"), ActorRole.PROFESSIONAL_REPAIRER), policy));
        assertFalse(evaluator.mayCreate(actor(Set.of(), ActorRole.RECYCLER), policy));

        AccessGrant combined = evaluator.evaluate(
                actor(Set.of("org-a"), ActorRole.MANUFACTURER, ActorRole.RECYCLER), owned, policy).wholeDocumentOnly();
        assertEquals(Set.of("*"), combined.read());
        assertEquals(Set.of("*", "header.dppStatus"), combined.write());
        assertFalse(evaluator.evaluate(actor(Set.of(), ActorRole.RECYCLER), foreign, policy).wholeDocumentOnly().canRead());
    }

    @Test
    void rolesWithoutPolicyEntryGetNothingAndMissingInputsFailClosed() {
        var dealer = actor(Set.of("org-a"), ActorRole.DEALER);
        assertEquals(AccessGrant.NONE, evaluator.evaluate(dealer, owned, policy));
        assertEquals(Set.of(), evaluator.lookupOrganizations(dealer, policy));
        assertThrows(NullPointerException.class, () -> evaluator.evaluate(dealer, null, policy));
        assertThrows(NullPointerException.class, () -> evaluator.evaluate(null, owned, policy));
        assertThrows(IllegalArgumentException.class, () -> actor(Set.of("org-a")));
    }

    private static TrustedAuthorizationContext actor(Set<String> organizations, ActorRole... roles) {
        return new TrustedAuthorizationContext("issuer", "subject", organizations, Set.of(roles));
    }
}
