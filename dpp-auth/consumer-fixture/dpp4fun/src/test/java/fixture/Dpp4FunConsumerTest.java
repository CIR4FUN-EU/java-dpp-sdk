package fixture;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import dppsdk.core.model.DataElementCollection;
import dppsdk.core.model.DigitalProductPassport;
import dppsdk.core.model.DppHeader;
import dppsdk.core.model.SingleValuedDataElement;
import java.util.List;
import org.junit.jupiter.api.Test;

import dppsdk.auth.*;
import dppsdk.dpp4fun.semantic.Dpp4FunSemanticProfile;
import dppsdk.dpp4fun.semantic.Dpp4FunSemanticResolver;

class Dpp4FunConsumerTest {
    @Test void optionalProfileAdapterResolvesWithoutBeingAnAccessDependency() {
        var profile = Dpp4FunSemanticProfile.loadDefault();
        var context = new SemanticProfileContext("dpp4fun", profile.profileVersion(),
                profile.contentSpecificationIds(), new Dpp4FunSemanticResolver());
        String policy = """
                {
                  "schemaVersion":"1","policyId":"fixture","policyVersion":"1.0.0",
                  "semanticProfileId":"dpp4fun","semanticProfileVersion":"%s",
                  "public":{"allowedHeaderPaths":[],"allowedSemanticPaths":["nameplate.brand"]},
                  "roles":{"RECYCLER":{"scope":"ANY","read":["nameplate","billOfMaterials.materialSet.*.name",
                                                             "billOfMaterials.materialSet.*"]}}
                }
                """.formatted(profile.profileVersion());
        var access = AuthorizationPolicyLoader.load(policy, context);
        var header = new DppHeader.Builder().contentSpecificationIds(profile.contentSpecificationIds()).build();
        var brand = new SingleValuedDataElement.Builder().elementId("brand")
                .valueDataType("xsd:string").value("Public brand").build();
        var serial = new SingleValuedDataElement.Builder().elementId("serialNumber")
                .valueDataType("xsd:string").value("Private serial").build();
        var nameplate = new DataElementCollection.Builder().elementId("nameplate")
                .dataElements(List.of(brand, serial)).build();
        var passport = new DigitalProductPassport.Builder().dppHeader(header)
                .dataElements(List.of(nameplate)).build();
        var projector = new PublicDisclosureProjector(new ObjectMapper());
        assertEquals("{\"disclosureVersion\":\"1\",\"data\":{\"nameplate\":{\"brand\":\"Public brand\"}}}",
                projector.project(passport, access, context).toString());
        assertThrows(IllegalArgumentException.class,
                () -> AuthorizationPolicyLoader.load(policy.replace("nameplate.brand", "nameplate.unknownLeaf"), context));
        assertThrows(IllegalArgumentException.class,
                () -> AuthorizationPolicyLoader.load(policy.replace("materialSet.*.name", "materialSet.*.unknownLeaf"), context));
        assertThrows(IllegalArgumentException.class,
                () -> AuthorizationPolicyLoader.load(policy.replace("\"nameplate\",", "\"nameplate.*\","), context));
    }
}
