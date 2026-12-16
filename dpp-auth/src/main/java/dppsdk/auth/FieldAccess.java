package dppsdk.auth;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Applies field grants to a complete expanded (canonical) passport JSON tree.
 *
 * <p>Path syntax: {@code "*"} covers every element. {@code "header.<field>"} covers one header field and is only
 * meaningful for writes, because the header stays visible to every reader. Any other path is a dot-separated
 * elementId chain and covers that element and everything below it, so {@code "repair.lastRepairDate"} grants one
 * field and {@code "repair"} the whole branch. A {@code "*"} segment matches every element at that level, which
 * addresses repeated items such as {@code "billOfMaterials.materialSet.*.name"}.</p>
 */
public final class FieldAccess {
    public static final String ALL = "*";
    public static final String HEADER_PREFIX = "header.";

    private FieldAccess() {
    }

    /** Returns a copy holding the header and only the elements and branches covered by {@code paths}. */
    public static JsonNode retain(JsonNode dpp, Set<String> paths) {
        ObjectNode copy = requireDpp(dpp).deepCopy();
        if (!paths.contains(ALL)) copy.set("elements", retainElements(copy.path("elements"), patterns(paths), 0));
        return copy;
    }

    /** Checks that {@code paths} cover every element of the passport, e.g. before an actor creates it. */
    public static boolean covers(JsonNode dpp, Set<String> paths) {
        return same(retain(dpp, paths), dpp);
    }

    /** Rejects any difference between the two passports outside the covered elements and header fields. */
    public static void requireChangesWithin(JsonNode before, JsonNode after, Set<String> paths) {
        if (!same(strip(before, paths), strip(after, paths))) {
            throw new AccessDeniedException("The change touches fields outside the write grant");
        }
    }

    private static ObjectNode strip(JsonNode dpp, Set<String> paths) {
        ObjectNode copy = requireDpp(dpp).deepCopy();
        for (String path : paths) {
            if (path.startsWith(HEADER_PREFIX)) copy.remove(path.substring(HEADER_PREFIX.length()));
        }
        if (paths.contains(ALL)) copy.remove("elements");
        else copy.set("elements", stripElements(copy.path("elements"), patterns(paths), 0));
        return copy;
    }

    private static ArrayNode retainElements(JsonNode elements, List<List<String>> patterns, int depth) {
        ArrayNode kept = JsonNodeFactory.instance.arrayNode();
        if (!elements.isArray()) return kept;
        for (JsonNode element : elements) {
            List<List<String>> matching = matching(patterns, element, depth);
            if (matching.isEmpty()) continue;
            if (matching.stream().anyMatch(pattern -> pattern.size() == depth + 1)) {
                kept.add(element);
                continue;
            }
            ArrayNode children = retainElements(element.path("elements"), matching, depth + 1);
            if (children.isEmpty() || !(element instanceof ObjectNode object)) continue;
            kept.add(object.deepCopy().set("elements", children));
        }
        return kept;
    }

    private static JsonNode stripElements(JsonNode elements, List<List<String>> patterns, int depth) {
        if (!elements.isArray()) return elements;
        ArrayNode rest = JsonNodeFactory.instance.arrayNode();
        for (JsonNode element : elements) {
            List<List<String>> matching = matching(patterns, element, depth);
            if (matching.stream().anyMatch(pattern -> pattern.size() == depth + 1)) continue;
            if (!matching.isEmpty() && element instanceof ObjectNode object && element.has("elements")) {
                rest.add(object.deepCopy().set("elements", stripElements(element.get("elements"), matching, depth + 1)));
            } else {
                rest.add(element);
            }
        }
        return rest;
    }

    private static List<List<String>> matching(List<List<String>> patterns, JsonNode element, int depth) {
        String elementId = element.path("elementId").asText(null);
        if (elementId == null) return List.of();
        List<List<String>> result = new ArrayList<>();
        for (List<String> pattern : patterns) {
            String segment = pattern.get(depth);
            if (segment.equals(ALL) || segment.equals(elementId)) result.add(pattern);
        }
        return result;
    }

    private static List<List<String>> patterns(Set<String> paths) {
        return paths.stream().filter(path -> !path.equals(ALL) && !path.startsWith(HEADER_PREFIX))
                .map(path -> Arrays.asList(path.split("\\.", -1))).toList();
    }

    private static ObjectNode requireDpp(JsonNode dpp) {
        if (!(dpp instanceof ObjectNode object)) throw new IllegalArgumentException("A canonical DPP object is required");
        return object;
    }

    private static boolean same(JsonNode left, JsonNode right) {
        if (left == right) return true;
        if (left == null || right == null || left.getNodeType() != right.getNodeType()) return false;
        if (left.isNumber()) {
            return left.numberType() == right.numberType() && left.numberValue().equals(right.numberValue());
        }
        if (left.isObject()) {
            if (left.size() != right.size()) return false;
            var fields = left.fields();
            while (fields.hasNext()) {
                var field = fields.next();
                if (!right.has(field.getKey()) || !same(field.getValue(), right.get(field.getKey()))) return false;
            }
            return true;
        }
        if (left.isArray()) {
            if (left.size() != right.size()) return false;
            for (int index = 0; index < left.size(); index++) {
                if (!same(left.get(index), right.get(index))) return false;
            }
            return true;
        }
        return left.equals(right);
    }
}
