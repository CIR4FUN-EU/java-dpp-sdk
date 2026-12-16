package dppsdk.auth;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dppsdk.core.semantic.DataElementKind;
import dppsdk.core.semantic.SemanticDefinition;
import dppsdk.core.semantic.SemanticPath;
import dppsdk.core.semantic.SemanticResolver;

class AuthorizationPolicyLoaderTest {
    static final SemanticResolver RESOLVER = (specifications, path) -> {
        if (!specifications.contains("test:1")) return Optional.empty();
        if (path.equals(SemanticPath.of("nameplate"))) return definition(DataElementKind.COLLECTION, "nameplate");
        if (path.equals(SemanticPath.of("nameplate", "brand"))) return definition(DataElementKind.SINGLE, "brand");
        if (path.equals(SemanticPath.of("materials", "1"))) return definition(DataElementKind.COLLECTION, "material_01");
        if (path.equals(SemanticPath.of("materials", "1", "name"))) return definition(DataElementKind.SINGLE, "name");
        return Optional.empty();
    };
    static final SemanticProfileContext CONTEXT = new SemanticProfileContext(
            "test-profile", "1.0.0", List.of("test:1"), RESOLVER);

    @Test
    void loadsRoleGrantsWithLeafBranchWildcardAndHeaderPaths() {
        AuthorizationPolicy policy = AuthorizationPolicyLoader.load(policy(), CONTEXT);

        RoleGrant manufacturer = policy.roles().get(ActorRole.MANUFACTURER);
        assertEquals(AccessScope.OWN_ORGANIZATION, manufacturer.scope());
        assertEquals(Set.of("*"), manufacturer.read());
        assertEquals(Set.of("*", "header.dppStatus"), manufacturer.write());
        RoleGrant recycler = policy.roles().get(ActorRole.RECYCLER);
        assertEquals(AccessScope.ANY, recycler.scope());
        assertEquals(Set.of("nameplate.brand", "materials.*.name"), recycler.read());
        assertEquals(Set.of(), recycler.write());
        assertNull(policy.roles().get(ActorRole.DEALER));
        assertThrows(UnsupportedOperationException.class, () -> policy.roles().put(ActorRole.DEALER, recycler));
    }

    @Test
    void acceptsAPublicOnlyPolicyWithoutRoles() {
        assertTrue(AuthorizationPolicyLoader.load(policy().replaceAll("(?s)\"roles\":\\{.*}\\s*}", "\"roles\":{}}"), CONTEXT)
                .roles().isEmpty());
    }

    @Test
    void rejectsUnknownDuplicateMismatchedAndUnresolvedPolicyInput() {
        for (String broken : List.of(
                policy().replace("\"public\":", "\"unknown\":true,\"public\":"),
                policy().replace("\"schemaVersion\":\"1\"", "\"schemaVersion\":\"2\""),
                policy().replace("test-profile", "other-profile"),
                policy().replace("\"policyId\":\"synthetic\"", "\"policyId\":\"synthetic\",\"policyId\":\"duplicate\""),
                policy().replace("RECYCLER", "ADMIN"),
                policy().replace("\"ANY\"", "\"EVERYONE\""),
                policy().replace("\"scope\":\"ANY\",", ""),
                policy().replace("\"nameplate.brand\",", "\"nameplate.unknown\","),
                policy().replace("\"materials.*.name\"", "\"materials.1.name\""),
                policy().replace("\"materials.*.name\"", "\"*.brand\""),
                policy().replace("\"materials.*.name\"", "\"header.dppStatus\""),
                policy().replace("\"header.dppStatus\"", "\"header.facilityId\""),
                policy().replace("\"header.dppStatus\"", "\"header.economicOperatorId\""),
                policy().replace("\"read\":[\"*\"]", "\"read\":[\"*\",\"*\"]"),
                policy().replace("\"read\":[\"*\"]", "\"read\":[\"*\"],\"delete\":true"))) {
            assertThrows(IllegalArgumentException.class, () -> AuthorizationPolicyLoader.load(broken, CONTEXT), broken);
        }

        SemanticResolver unresolved = (specifications, path) ->
                Optional.of(new SemanticDefinition(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false, false));
        assertThrows(IllegalArgumentException.class, () -> AuthorizationPolicyLoader.load(policy(),
                new SemanticProfileContext("test-profile", "1.0.0", List.of("test:1"), unresolved)));
    }

    static String policy() {
        return """
                {"schemaVersion":"1","policyId":"synthetic","policyVersion":"1.0.0",
                 "semanticProfileId":"test-profile","semanticProfileVersion":"1.0.0",
                 "public":{"allowedHeaderPaths":["digitalProductPassportId"],"allowedSemanticPaths":["nameplate.brand"]},
                 "roles":{
                  "MANUFACTURER":{"scope":"OWN_ORGANIZATION","read":["*"],"write":["*","header.dppStatus"]},
                  "PROFESSIONAL_REPAIRER":{"scope":"ANY","read":["nameplate"],"write":["nameplate.brand"]},
                  "RECYCLER":{"scope":"ANY","read":["nameplate.brand","materials.*.name"]}
                 }}
                """;
    }

    private static Optional<SemanticDefinition> definition(DataElementKind kind, String elementId) {
        return Optional.of(new SemanticDefinition(Optional.of(kind), Optional.of(elementId),
                Optional.of("urn:test:" + elementId), Optional.of("xsd:string")));
    }
}
