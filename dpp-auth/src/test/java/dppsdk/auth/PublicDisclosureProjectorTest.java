package dppsdk.auth;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import dppsdk.core.model.DataElement;
import dppsdk.core.model.DataElementCollection;
import dppsdk.core.model.DigitalProductPassport;
import dppsdk.core.model.DppHeader;
import dppsdk.core.model.MultiLanguageDataElement;
import dppsdk.core.model.MultiLanguageValue;
import dppsdk.core.model.MultiValuedDataElement;
import dppsdk.core.model.RelatedResource;
import dppsdk.core.model.SingleValuedDataElement;
import dppsdk.core.semantic.DataElementKind;
import dppsdk.core.semantic.SemanticDefinition;
import dppsdk.core.semantic.SemanticPath;
import dppsdk.core.semantic.SemanticResolver;

class PublicDisclosureProjectorTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void returnsDetachedExactVersionedShapeForUniqueApprovedScalars() {
        SemanticProfileContext context = context();
        AuthorizationPolicy policy = AuthorizationPolicyLoader.load(policy("nameplate.brand"), context);
        DigitalProductPassport passport = passport(List.of(collection("nameplate", List.of(
                single("brand", "synthetic"), single("serialNumber", "secret")))));

        var disclosure = new PublicDisclosureProjector(mapper).project(passport, policy, context);

        assertEquals("{\"disclosureVersion\":\"1\",\"data\":{\"digitalProductPassportId\":\"dpp-1\",\"nameplate\":{\"brand\":\"synthetic\"}}}",
                disclosure.toString());
        assertFalse(disclosure.toString().contains("secret"));
        DataElementCollection nameplate = (DataElementCollection) passport.getDataElements().get(0);
        assertEquals("synthetic", ((SingleValuedDataElement) nameplate.getDataElements().get(0)).getValue());
    }

    @Test
    void omitsAllFiveVariantsWhenPathIsRepeatedAmbiguousComplexOrNotSingleValued() {
        SemanticProfileContext context = context();
        AuthorizationPolicy policy = AuthorizationPolicyLoader.load(policy("nameplate.brand"), context);
        List<DataElement> elements = List.of(
                single("brand", "synthetic"),
                single("complex", java.util.Map.of("nested", "secret")),
                new MultiValuedDataElement.Builder().elementId("multi").valueDataType("xsd:string")
                        .dataElements(List.of(single("item", "secret"))).build(),
                new MultiLanguageDataElement.Builder().elementId("localized")
                        .values(List.of(new MultiLanguageValue.Builder().language("en").value("secret").build())).build(),
                new RelatedResource.Builder().elementId("link").url("https://secret.invalid").build());
        var projector = new PublicDisclosureProjector(mapper);

        var result = projector.project(passport(List.of(collection("nameplate", elements))), policy, context);
        var duplicate = projector.project(passport(List.of(collection("nameplate", List.of(
                single("brand", "first"), single("brand", "second"))))), policy, context);

        assertEquals("{\"disclosureVersion\":\"1\",\"data\":{\"digitalProductPassportId\":\"dpp-1\",\"nameplate\":{\"brand\":\"synthetic\"}}}", result.toString());
        assertEquals("{\"disclosureVersion\":\"1\",\"data\":{\"digitalProductPassportId\":\"dpp-1\"}}", duplicate.toString());
        assertFalse(result.toString().contains("secret"));
        assertFalse(result.toString().contains("secret.invalid"));
        assertFalse(result.toString().contains("first"));
        assertFalse(result.toString().contains("second"));
        assertThrows(IllegalArgumentException.class, () -> AuthorizationPolicyLoader.load(policy("nameplate.0"), context));
    }

    @Test
    void rejectsMismatchedResolvedMetadataAndAmbiguousContentSpecificationIdentity() {
        SemanticProfileContext context = context();
        AuthorizationPolicy policy = AuthorizationPolicyLoader.load(policy("nameplate.brand"), context);
        var projector = new PublicDisclosureProjector(mapper);
        DigitalProductPassport wrongDictionary = passport(List.of(collection("nameplate", List.of(
                new SingleValuedDataElement.Builder().elementId("brand").dictionaryReference("urn:other:brand")
                        .valueDataType("xsd:string").value("must not disclose").build()))));
        DigitalProductPassport wrongType = passport(List.of(collection("nameplate", List.of(
                new SingleValuedDataElement.Builder().elementId("brand").dictionaryReference("urn:test:brand")
                        .valueDataType("xsd:integer").value("must not disclose").build()))));
        DigitalProductPassport duplicateSpecifications = new DigitalProductPassport.Builder()
                .dppHeader(new DppHeader.Builder().digitalProductPassportId("dpp-1")
                        .economicOperatorId("private-org").contentSpecificationIds(List.of("test:1", "test:1")).build())
                .dataElements(List.of(collection("nameplate", List.of(
                        new SingleValuedDataElement.Builder().elementId("brand").dictionaryReference("urn:test:brand")
                                .valueDataType("xsd:string").value("must not disclose").build())))).build();

        var wrongDictionaryResult = projector.project(wrongDictionary, policy, context);
        var wrongTypeResult = projector.project(wrongType, policy, context);
        assertEquals("{\"disclosureVersion\":\"1\",\"data\":{\"digitalProductPassportId\":\"dpp-1\"}}",
                wrongDictionaryResult.toString());
        assertEquals(wrongDictionaryResult, wrongTypeResult);
        assertThrows(IllegalArgumentException.class, () -> projector.project(duplicateSpecifications, policy, context));
    }

    private SemanticProfileContext context() {
        return new SemanticProfileContext("test-profile", "1.0.0", List.of("test:1"), (specs, path) ->
                specs.contains("test:1") && path.equals(SemanticPath.of("nameplate", "brand"))
                        ? Optional.of(new SemanticDefinition(Optional.of(DataElementKind.SINGLE), Optional.of("brand"),
                                Optional.of("urn:test:brand"), Optional.of("xsd:string"))) : Optional.empty());
    }

    private DigitalProductPassport passport(List<DataElement> elements) {
        return new DigitalProductPassport.Builder().dppHeader(new DppHeader.Builder()
                .digitalProductPassportId("dpp-1").economicOperatorId("private-org")
                .contentSpecificationIds(List.of("test:1")).build()).dataElements(elements).build();
    }

    private static DataElementCollection collection(String id, List<DataElement> elements) {
        return new DataElementCollection.Builder().elementId(id).dataElements(elements).build();
    }

    private static SingleValuedDataElement single(String id, Object value) {
        return new SingleValuedDataElement.Builder().elementId(id).dictionaryReference("urn:test:" + id)
                .value(value).valueDataType("xsd:string").build();
    }

    private static String policy(String... paths) {
        String semantic = java.util.Arrays.stream(paths).map(path -> "\"" + path + "\"")
                .collect(java.util.stream.Collectors.joining(","));
        return """
                {"schemaVersion":"1","policyId":"synthetic","policyVersion":"1.0.0",
                 "semanticProfileId":"test-profile","semanticProfileVersion":"1.0.0",
                 "public":{"allowedHeaderPaths":["digitalProductPassportId"],"allowedSemanticPaths":[%s]},
                 "roles":{}}
                """.formatted(semantic);
    }
}
