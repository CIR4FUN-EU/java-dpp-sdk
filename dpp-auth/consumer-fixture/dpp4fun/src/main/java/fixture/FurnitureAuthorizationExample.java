package fixture;

import com.fasterxml.jackson.databind.ObjectMapper;
import dppsdk.auth.AccessDeniedException;
import dppsdk.auth.ActorRole;
import dppsdk.auth.AuthorizationEvaluator;
import dppsdk.auth.AuthorizationPolicyLoader;
import dppsdk.auth.AuthorizationResource;
import dppsdk.auth.FieldAccess;
import dppsdk.auth.PublicDisclosureProjector;
import dppsdk.auth.SemanticProfileContext;
import dppsdk.auth.TrustedAuthorizationContext;
import dppsdk.core.model.Granularity;
import dppsdk.dpp4fun.model.Dpp4Fun;
import dppsdk.dpp4fun.model.aspect.Nameplate;
import dppsdk.dpp4fun.semantic.Dpp4FunSemanticProfile;
import dppsdk.dpp4fun.semantic.Dpp4FunSemanticResolver;
import dppsdk.dpp4fun.transport.Dpp4FunJsonCodec;
import dppsdk.dpp4fun.validation.Dpp4FunValidationService;

import java.io.InputStream;
import java.util.Set;

public final class FurnitureAuthorizationExample {
    public static void main(String[] args) throws Exception {
        var furniture = Dpp4Fun.builder()
                .digitalProductPassportId("urn:example:dpp:chair")
                .uniqueProductIdentifier("urn:example:product:chair")
                .economicOperatorId("urn:example:operator:furniture")
                .dppStatus("active").granularity(Granularity.MODEL)
                .nameplate(Nameplate.builder().brand("Example Brand")
                        .manufacturerName("Internal Manufacturer").build())
                .build();
        validate(furniture);
        var passport = furniture.asDigitalProductPassport();
        var header = passport.getDppHeader();
        var resource = new AuthorizationResource(header.getDigitalProductPassportId(), header.getEconomicOperatorId());

        var profile = Dpp4FunSemanticProfile.loadDefault();
        var context = new SemanticProfileContext("dpp4fun", profile.profileVersion(),
                profile.contentSpecificationIds(), new Dpp4FunSemanticResolver(profile));
        try (InputStream policyJson = FurnitureAuthorizationExample.class.getResourceAsStream("/dpp4fun-policy.json")) {
            var policy = AuthorizationPolicyLoader.load(policyJson, context);
            // Stand-ins for roles and organizations mapped from verified access-token claims.
            var manufacturer = new TrustedAuthorizationContext("example-issuer", "furniture-manufacturer",
                    Set.of("urn:example:operator:furniture"), Set.of(ActorRole.MANUFACTURER));
            var foreignManufacturer = new TrustedAuthorizationContext("example-issuer", "other-manufacturer",
                    Set.of("urn:example:operator:other"), Set.of(ActorRole.MANUFACTURER));
            var recycler = new TrustedAuthorizationContext("example-issuer", "recycler",
                    Set.of(), Set.of(ActorRole.RECYCLER));
            var evaluator = new AuthorizationEvaluator();
            var owner = evaluator.evaluate(manufacturer, resource, policy);
            if (!owner.canRead()) throw new IllegalStateException("Owner read denied");
            System.out.println("Manufacturer reads " + owner.read() + " and writes " + owner.write());
            if (evaluator.evaluate(foreignManufacturer, resource, policy).canRead())
                throw new IllegalStateException("Foreign manufacturer must not read");
            System.out.println("Foreign manufacturer has no access");

            var json = new ObjectMapper();
            var codec = new Dpp4FunJsonCodec();
            var before = json.readTree(codec.toExpandedJson(furniture));
            var recyclerView = FieldAccess.retain(before, evaluator.evaluate(recycler, resource, policy).read());
            System.out.println("Recycler view elements " + recyclerView.path("elements"));

            var view = new PublicDisclosureProjector(json).project(passport, policy, context);
            var expectedData = json.readTree("""
                    {"digitalProductPassportId":"urn:example:dpp:chair","nameplate":{"brand":"Example Brand"}}
                    """);
            if (!expectedData.equals(view.path("data"))) throw new IllegalStateException("Unexpected disclosure");
            System.out.println("Public view " + view);

            var revisedNameplate = furniture.getNameplate().toBuilder().brand("Revised Brand").build();
            var revised = furniture.toBuilder().nameplate(revisedNameplate).build();
            validate(revised);
            FieldAccess.requireChangesWithin(before, json.readTree(codec.toExpandedJson(revised)), owner.write());
            System.out.println("Brand-only canonical change verified");

            var tampered = revised.toBuilder()
                    .nameplate(revisedNameplate.toBuilder().manufacturerName("Changed Manufacturer").build())
                    .build();
            try {
                FieldAccess.requireChangesWithin(before, json.readTree(codec.toExpandedJson(tampered)), owner.write());
                throw new IllegalStateException("A second field changed and should have been rejected");
            } catch (AccessDeniedException expected) {
                System.out.println("Brand change with a second field rejected");
            }
            // A service persists the verified candidate here against the same stored revision.
        }
    }

    private static void validate(Dpp4Fun passport) {
        var findings = new Dpp4FunValidationService().validate(passport);
        if (!findings.isValid()) throw new IllegalStateException(findings.issues().toString());
    }
}
