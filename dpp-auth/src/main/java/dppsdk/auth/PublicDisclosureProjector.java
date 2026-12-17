package dppsdk.auth;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import dppsdk.core.model.DataElement;
import dppsdk.core.model.DataElementCollection;
import dppsdk.core.model.DigitalProductPassport;
import dppsdk.core.model.DppHeader;
import dppsdk.core.model.SingleValuedDataElement;
import dppsdk.core.semantic.SemanticPath;

/** Builds a detached, noncanonical disclosure from only unique approved scalar values. */
public final class PublicDisclosureProjector {
    private final ObjectMapper mapper;

    public PublicDisclosureProjector(ObjectMapper mapper) {
        this.mapper = java.util.Objects.requireNonNull(mapper, "mapper");
    }

    public ObjectNode project(DigitalProductPassport passport, AuthorizationPolicy policy, SemanticProfileContext context) {
        if (passport == null || policy == null || !policy.matches(context)) {
            throw new IllegalArgumentException("A DPP and matching access profile are required");
        }
        List<String> contentSpecifications = passport.getDppHeader().getContentSpecificationIds();
        if (!context.supports(contentSpecifications)) {
            throw new IllegalArgumentException("DPP content specification does not match the access profile");
        }

        ObjectNode response = mapper.createObjectNode();
        response.put("disclosureVersion", "1");
        ObjectNode data = response.putObject("data");
        DppHeader header = passport.getDppHeader();
        for (String name : policy.publicHeaderPaths()) {
            Object value = headerValue(header, name);
            if (value != null) {
                JsonNode scalar = mapper.valueToTree(value);
                if (scalar.isValueNode() && !scalar.isNull()) data.set(name, scalar);
            }
        }
        for (String value : policy.publicSemanticPaths()) {
            SemanticPath path = AuthorizationPolicyLoader.semanticPath(value);
            var definition = context.resolver().resolve(contentSpecifications, path).orElse(null);
            if (!AuthorizationPolicyLoader.isResolvedSingle(definition, path)) continue;
            SingleValuedDataElement selected = uniqueLeaf(passport.getDataElements(), path.segments(), 0);
            if (selected == null
                    || (definition.dictionaryReferenceResolved() && definition.dictionaryReference().isPresent()
                        && !java.util.Objects.equals(definition.dictionaryReference().get(), selected.getDictionaryReference()))
                    || (definition.valueDataTypeResolved() && definition.valueDataType().isPresent()
                        && !java.util.Objects.equals(definition.valueDataType().get(), selected.getValueDataType()))
                    || !isScalar(selected.getValue())) continue;
            JsonNode scalar = mapper.valueToTree(selected.getValue());
            if (!scalar.isValueNode() || scalar.isNull()) continue;
            put(data, path.segments(), scalar);
        }
        return response;
    }

    private static Object headerValue(DppHeader header, String name) {
        return switch (name) {
            case "digitalProductPassportId" -> header.getDigitalProductPassportId();
            case "uniqueProductIdentifier" -> header.getUniqueProductIdentifier();
            case "economicOperatorId" -> header.getEconomicOperatorId();
            case "granularity" -> header.getGranularity() == null ? null : switch (header.getGranularity()) {
                case MODEL -> "model";
                case BATCH -> "batch";
                case ITEM -> "item";
            };
            case "dppSchemaVersion" -> header.getDppSchemaVersion();
            case "dppStatus" -> header.getDppStatus();
            case "lastUpdated" -> header.getLastUpdated() == null ? null : header.getLastUpdated().toString();
            default -> null;
        };
    }

    private static SingleValuedDataElement uniqueLeaf(List<DataElement> elements, List<String> segments, int index) {
        if (index >= segments.size() || segments.get(index).chars().allMatch(Character::isDigit)) return null;
        List<DataElement> matches = new ArrayList<>();
        for (DataElement element : elements) {
            if (segments.get(index).equals(element.getElementId())) matches.add(element);
        }
        if (matches.size() != 1) return null;
        DataElement match = matches.get(0);
        if (index == segments.size() - 1) {
            return match instanceof SingleValuedDataElement single ? single : null;
        }
        if (!(match instanceof DataElementCollection collection)) return null;
        return uniqueLeaf(collection.getDataElements(), segments, index + 1);
    }

    private static boolean isScalar(Object value) {
        return value instanceof String || value instanceof Boolean || value instanceof Byte
                || value instanceof Short || value instanceof Integer || value instanceof Long
                || value instanceof java.math.BigInteger || value instanceof java.math.BigDecimal
                || value instanceof Float floatNumber && Float.isFinite(floatNumber)
                || value instanceof Double doubleNumber && Double.isFinite(doubleNumber);
    }

    private void put(ObjectNode root, List<String> path, JsonNode value) {
        ObjectNode cursor = root;
        for (int index = 0; index < path.size() - 1; index++) {
            String segment = path.get(index);
            if (cursor.has(segment) && !cursor.get(segment).isObject()) return;
            if (!cursor.has(segment)) cursor.putObject(segment);
            cursor = (ObjectNode) cursor.get(segment);
        }
        cursor.set(path.get(path.size() - 1), value.deepCopy());
    }
}
