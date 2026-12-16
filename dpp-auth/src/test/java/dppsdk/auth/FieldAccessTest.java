package dppsdk.auth;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Set;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

class FieldAccessTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void retainKeepsHeaderAndOnlyGrantedLeavesBranchesAndRepeatedItems() throws Exception {
        JsonNode dpp = dpp();

        assertEquals(dpp, FieldAccess.retain(dpp, Set.of("*")));
        JsonNode leaf = FieldAccess.retain(dpp, Set.of("nameplate.brand"));
        assertEquals("active", leaf.path("dppStatus").asText());
        assertEquals(1, leaf.path("elements").size());
        assertEquals(1, leaf.path("elements").get(0).path("elements").size());
        assertEquals("brand", leaf.at("/elements/0/elements/0/elementId").asText());
        assertEquals(dpp.at("/elements/0"), FieldAccess.retain(dpp, Set.of("nameplate")).at("/elements/0"));
        JsonNode names = FieldAccess.retain(dpp, Set.of("materials.*.name"));
        assertEquals(2, names.at("/elements/0/elements").size());
        assertEquals("name", names.at("/elements/0/elements/1/elements/0/elementId").asText());
        assertEquals(1, names.at("/elements/0/elements/1/elements").size());
        assertEquals(0, FieldAccess.retain(dpp, Set.of()).path("elements").size());
        assertEquals(0, FieldAccess.retain(dpp, Set.of("header.dppStatus")).path("elements").size());
    }

    @Test
    void changesInsideALeafOrBranchPassAndAnythingElseIsDenied() throws Exception {
        JsonNode before = dpp();
        ObjectNode brand = (ObjectNode) before.deepCopy();
        ((ObjectNode) brand.at("/elements/0/elements/0")).put("value", "Other");
        ObjectNode manufacturer = (ObjectNode) before.deepCopy();
        ((ObjectNode) manufacturer.at("/elements/0/elements/1")).put("value", "Other Corp");
        ObjectNode status = (ObjectNode) before.deepCopy();
        status.put("dppStatus", "inactive");

        FieldAccess.requireChangesWithin(before, brand, Set.of("nameplate.brand"));
        FieldAccess.requireChangesWithin(before, manufacturer, Set.of("nameplate"));
        FieldAccess.requireChangesWithin(before, status, Set.of("header.dppStatus"));
        FieldAccess.requireChangesWithin(before, manufacturer, Set.of("*"));
        assertThrows(AccessDeniedException.class, () -> FieldAccess.requireChangesWithin(before, manufacturer, Set.of("nameplate.brand")));
        assertThrows(AccessDeniedException.class, () -> FieldAccess.requireChangesWithin(before, status, Set.of("*")));
        assertThrows(AccessDeniedException.class, () -> FieldAccess.requireChangesWithin(before, brand, Set.of()));
    }

    @Test
    void addingOrRemovingElementsIsAllowedOnlyInsideAGrantedBranch() throws Exception {
        JsonNode before = dpp();
        ObjectNode added = (ObjectNode) before.deepCopy();
        ((com.fasterxml.jackson.databind.node.ArrayNode) added.at("/elements/1/elements")).add(MAPPER.readTree(
                "{\"objectType\":\"DataElementCollection\",\"elementId\":\"material_03\",\"elements\":[]}"));
        ObjectNode removed = (ObjectNode) before.deepCopy();
        ((com.fasterxml.jackson.databind.node.ArrayNode) removed.at("/elements/0/elements")).remove(1);

        FieldAccess.requireChangesWithin(before, added, Set.of("materials"));
        assertThrows(AccessDeniedException.class, () -> FieldAccess.requireChangesWithin(before, added, Set.of("materials.*.name")));
        FieldAccess.requireChangesWithin(before, removed, Set.of("nameplate.manufacturer"));
        assertThrows(AccessDeniedException.class, () -> FieldAccess.requireChangesWithin(before, removed, Set.of("nameplate.brand")));
    }

    @Test
    void coversRequiresEveryElementToBeGranted() throws Exception {
        assertTrue(FieldAccess.covers(dpp(), Set.of("*")));
        assertTrue(FieldAccess.covers(dpp(), Set.of("nameplate", "materials")));
        assertFalse(FieldAccess.covers(dpp(), Set.of("nameplate")));
        assertFalse(FieldAccess.covers(dpp(), Set.of("nameplate", "materials.*.name")));
    }

    private static JsonNode dpp() throws Exception {
        return MAPPER.readTree("""
                {"digitalProductPassportId":"dpp-a","economicOperatorId":"org-a","dppStatus":"active",
                 "elements":[
                  {"objectType":"DataElementCollection","elementId":"nameplate","elements":[
                    {"objectType":"SingleValuedDataElement","elementId":"brand","value":"Brand"},
                    {"objectType":"SingleValuedDataElement","elementId":"manufacturer","value":"Corp"}]},
                  {"objectType":"DataElementCollection","elementId":"materials","elements":[
                    {"objectType":"DataElementCollection","elementId":"material_01","elements":[
                      {"objectType":"SingleValuedDataElement","elementId":"name","value":"Oak"}]},
                    {"objectType":"DataElementCollection","elementId":"material_02","elements":[
                      {"objectType":"SingleValuedDataElement","elementId":"name","value":"Steel"},
                      {"objectType":"SingleValuedDataElement","elementId":"portion","value":0.2}]}]}]}
                """);
    }
}
