package fixture;

import com.fasterxml.jackson.databind.ObjectMapper;
import dppsdk.auth.ActorRole;
import dppsdk.auth.AuthorizationEvaluator;
import dppsdk.auth.AuthorizationPolicyLoader;
import dppsdk.auth.AuthorizationResource;
import dppsdk.auth.FieldAccess;
import dppsdk.auth.PublicDisclosureProjector;
import dppsdk.auth.SemanticProfileContext;
import dppsdk.auth.TrustedAuthorizationContext;
import dppsdk.core.model.DigitalProductPassport;
import dppsdk.core.model.DppHeader;
import dppsdk.core.model.Granularity;
import dppsdk.core.model.SingleValuedDataElement;
import dppsdk.core.semantic.DataElementKind;
import dppsdk.core.semantic.SemanticDefinition;
import dppsdk.core.semantic.SemanticPath;
import dppsdk.core.semantic.SemanticResolver;
import dppsdk.core.transport.json.DppJsonCodec;
import dppsdk.core.validation.DppValidator;
import dppsdk.core.validation.format.DataFormatValidator;

import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class CoreAuthorizationExample {
    public static void main(String[] args) throws Exception {
        var specifications = List.of("urn:example:specification:label:1");
        var labelPath = SemanticPath.of("label");
        var labelDefinition = new SemanticDefinition(Optional.of(DataElementKind.SINGLE),
                Optional.of("label"), Optional.of("urn:example:field:label"), Optional.of("xsd:string"));
        SemanticResolver resolver = (specIds, path) ->
                specIds.equals(specifications) && path.equals(labelPath)
                        ? Optional.of(labelDefinition) : Optional.empty();
        var context = new SemanticProfileContext("example-core", "1.0.0", specifications, resolver);

        var header = new DppHeader.Builder()
                .digitalProductPassportId("urn:example:dpp:item")
                .uniqueProductIdentifier("urn:example:product:item")
                .economicOperatorId("urn:example:operator:core")
                .granularity(Granularity.ITEM).dppSchemaVersion("EN18223:2026")
                .dppStatus("active").lastUpdated(Instant.parse("2026-11-27T12:00:00Z"))
                .contentSpecificationIds(specifications).build();
        var label = new SingleValuedDataElement.Builder().elementId("label")
                .dictionaryReference("urn:example:field:label").valueDataType("xsd:string")
                .value("Example label").build();
        var passport = new DigitalProductPassport.Builder().dppHeader(header)
                .dataElements(List.of(label)).build();
        validate(passport);

        try (InputStream policyJson = CoreAuthorizationExample.class.getResourceAsStream("/core-policy.json")) {
            var policy = AuthorizationPolicyLoader.load(policyJson, context);
            var resource = new AuthorizationResource(header.getDigitalProductPassportId(), header.getEconomicOperatorId());
            // Stand-in for verified identity mapping in the consuming application.
            var manufacturer = new TrustedAuthorizationContext("example-issuer", "core-manufacturer",
                    Set.of("urn:example:operator:core"), Set.of(ActorRole.MANUFACTURER));
            var json = new ObjectMapper();
            var view = new PublicDisclosureProjector(json).project(passport, policy, context);
            if (!json.readTree("{\"label\":\"Example label\"}").equals(view.path("data"))) {
                throw new IllegalStateException("Unexpected Core disclosure");
            }
            System.out.println("Public view " + view);

            var grant = new AuthorizationEvaluator().evaluate(manufacturer, resource, policy);
            if (!grant.canRead()) throw new IllegalStateException("Owner read denied");
            var revised = passport.toBuilder()
                    .dataElements(List.of(label.toBuilder().value("Revised label").build())).build();
            validate(revised);
            var codec = new DppJsonCodec();
            FieldAccess.requireChangesWithin(json.readTree(codec.toExpandedJson(passport)),
                    json.readTree(codec.toExpandedJson(revised)), grant.write());
            System.out.println("Label-only canonical change verified");
        }
    }

    private static void validate(DigitalProductPassport passport) {
        var model = new DppValidator().validate(passport);
        var format = new DataFormatValidator().validate(passport);
        if (!model.isValid() || !format.isValid()) {
            throw new IllegalStateException("Invalid Core passport: " + model.issues() + " " + format.issues());
        }
    }
}
