package fixture;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import dppsdk.auth.*;
import dppsdk.core.model.*;
import dppsdk.core.semantic.*;

class ConsumerTest {
    @Test void exercisesPolicyAuthorizationProjectionAndMutationWithOnlyCoreAndAuth() throws Exception {
        SemanticResolver resolver = (specs, path) -> !specs.contains("fixture:1") ? Optional.empty()
                : path.equals(SemanticPath.of("nameplate", "brand"))
                ? Optional.of(new SemanticDefinition(Optional.of(DataElementKind.SINGLE), Optional.of("brand"),
                        Optional.of("urn:fixture:brand"), Optional.of("xsd:string")))
                : path.equals(SemanticPath.of("nameplate"))
                ? Optional.of(new SemanticDefinition(Optional.of(DataElementKind.COLLECTION), Optional.of("nameplate"),
                        Optional.empty(), Optional.empty())) : Optional.empty();
        var context = new SemanticProfileContext("fixture", "1.0.0", List.of("fixture:1"), resolver);
        String json = """
                {"schemaVersion":"1","policyId":"fixture","policyVersion":"1.0.0","semanticProfileId":"fixture",
                 "semanticProfileVersion":"1.0.0",
                 "public":{"allowedHeaderPaths":["digitalProductPassportId"],"allowedSemanticPaths":["nameplate.brand"]},
                 "roles":{"MANUFACTURER":{"scope":"OWN_ORGANIZATION","read":["*"],"write":["nameplate.brand"]},
                          "RECYCLER":{"scope":"ANY","read":["nameplate"]}}}
                """;
        AuthorizationPolicy policy = AuthorizationPolicyLoader.load(json, context);
        var manufacturer = new TrustedAuthorizationContext("fixture-issuer", "subject", Set.of("org-a"), Set.of(ActorRole.MANUFACTURER));
        var recycler = new TrustedAuthorizationContext("fixture-issuer", "recycler", Set.of(), Set.of(ActorRole.RECYCLER));
        var evaluator = new AuthorizationEvaluator();
        var owned = new AuthorizationResource("dpp-1", "org-a");
        assertEquals(AccessGrant.NONE, evaluator.evaluate(manufacturer, new AuthorizationResource("dpp-2", "org-b"), policy));
        assertEquals(Set.of("nameplate"), evaluator.evaluate(recycler, owned, policy).read());

        var brand = new SingleValuedDataElement.Builder().elementId("brand").dictionaryReference("urn:fixture:brand")
                .valueDataType("xsd:string").value("public").build();
        var nameplate = new DataElementCollection.Builder().elementId("nameplate").dataElements(List.of(brand)).build();
        var dpp = new DigitalProductPassport.Builder().dppHeader(new DppHeader.Builder()
                .digitalProductPassportId("dpp-1").economicOperatorId("org-a")
                .contentSpecificationIds(List.of("fixture:1")).build()).dataElements(List.of(nameplate)).build();
        assertEquals("{\"disclosureVersion\":\"1\",\"data\":{\"digitalProductPassportId\":\"dpp-1\",\"nameplate\":{\"brand\":\"public\"}}}",
                new PublicDisclosureProjector(new ObjectMapper()).project(dpp, policy, context).toString());

        ObjectMapper mapper = new ObjectMapper();
        var before = mapper.readTree("{\"economicOperatorId\":\"org-a\",\"elements\":[{\"elementId\":\"nameplate\",\"objectType\":\"DataElementCollection\",\"elements\":[{\"elementId\":\"brand\",\"objectType\":\"SingleValuedDataElement\",\"value\":\"old\"}]}]}");
        var after = mapper.readTree(before.toString().replace("\"old\"", "\"new\""));
        var write = evaluator.evaluate(manufacturer, owned, policy).write();
        FieldAccess.requireChangesWithin(before, after, write);
        assertThrows(AccessDeniedException.class, () -> FieldAccess.requireChangesWithin(before,
                mapper.readTree(after.toString().replace("org-a", "org-b")), write));
        assertThrows(AccessDeniedException.class, () -> FieldAccess.requireChangesWithin(before, after,
                evaluator.evaluate(recycler, owned, policy).write()));
    }
}
