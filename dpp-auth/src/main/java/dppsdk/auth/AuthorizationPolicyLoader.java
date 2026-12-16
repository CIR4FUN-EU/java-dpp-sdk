package dppsdk.auth;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import dppsdk.core.semantic.DataElementKind;
import dppsdk.core.semantic.SemanticDefinition;
import dppsdk.core.semantic.SemanticPath;

/** Strict loader for the versioned JSON access-policy grammar. */
public final class AuthorizationPolicyLoader {
    static final Set<String> HEADER_FIELDS = Set.of("digitalProductPassportId",
            "uniqueProductIdentifier", "economicOperatorId", "granularity", "dppSchemaVersion",
            "dppStatus", "lastUpdated");
    /** Identifiers and the economic operator are immutable, so no policy may grant writing them. */
    private static final Set<String> WRITABLE_HEADER_FIELDS = Set.of("granularity", "dppSchemaVersion", "dppStatus",
            "lastUpdated");
    private final ObjectMapper mapper;

    public AuthorizationPolicyLoader() {
        JsonFactory factory = JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
        mapper = new ObjectMapper(factory).enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    public static AuthorizationPolicy load(String json, SemanticProfileContext context) {
        return new AuthorizationPolicyLoader().parseJson(json, context);
    }

    public static AuthorizationPolicy load(InputStream json, SemanticProfileContext context) {
        return new AuthorizationPolicyLoader().parseStream(json, context);
    }

    private AuthorizationPolicy parseJson(String json, SemanticProfileContext context) {
        if (json == null) throw invalid("Policy JSON is missing");
        try {
            return parse(mapper.readTree(json), context);
        } catch (IOException | RuntimeException exception) {
            if (exception instanceof IllegalArgumentException invalid) throw invalid;
            throw new IllegalArgumentException("Invalid access policy JSON", exception);
        }
    }

    private AuthorizationPolicy parseStream(InputStream json, SemanticProfileContext context) {
        if (json == null) throw invalid("Policy stream is missing");
        try {
            return parse(mapper.readTree(json), context);
        } catch (IOException | RuntimeException exception) {
            if (exception instanceof IllegalArgumentException invalid) throw invalid;
            throw new IllegalArgumentException("Invalid access policy JSON", exception);
        }
    }

    private static AuthorizationPolicy parse(JsonNode root, SemanticProfileContext context) {
        fields(root, Set.of("schemaVersion", "policyId", "policyVersion", "semanticProfileId",
                "semanticProfileVersion", "public", "roles"), "policy");
        if (!"1".equals(text(root, "schemaVersion"))) throw invalid("Unsupported schemaVersion");
        String policyVersion = text(root, "policyVersion");
        if (!policyVersion.matches("\\d+\\.\\d+\\.\\d+")) throw invalid("policyVersion must be semantic");
        if (context == null) throw invalid("Semantic profile context is missing");
        String profileId = text(root, "semanticProfileId");
        String profileVersion = text(root, "semanticProfileVersion");
        if (!profileId.equals(context.profileId()) || !profileVersion.equals(context.profileVersion())) {
            throw invalid("Policy semantic profile does not match the configured profile");
        }

        JsonNode publicNode = object(root, "public");
        fields(publicNode, Set.of("allowedHeaderPaths", "allowedSemanticPaths"), "public");
        Set<String> header = strings(publicNode, "allowedHeaderPaths");
        if (!HEADER_FIELDS.containsAll(header)) throw invalid("Unknown public header path");
        Set<String> publicPaths = strings(publicNode, "allowedSemanticPaths");
        for (String path : publicPaths) validateSinglePath(path, context);

        JsonNode rolesNode = root.path("roles");
        if (!rolesNode.isObject()) throw invalid("roles must be an object");
        Map<ActorRole, RoleGrant> roles = new EnumMap<>(ActorRole.class);
        var entries = rolesNode.fields();
        while (entries.hasNext()) {
            var entry = entries.next();
            ActorRole role = role(entry.getKey());
            JsonNode grant = entry.getValue();
            fields(grant, Set.of("scope", "read", "write"), entry.getKey());
            AccessScope scope = scope(text(grant, "scope"));
            Set<String> read = grant.has("read") ? strings(grant, "read") : Set.of();
            Set<String> write = grant.has("write") ? strings(grant, "write") : Set.of();
            for (String path : read) validateFieldPath(path, context, false);
            for (String path : write) validateFieldPath(path, context, true);
            roles.put(role, new RoleGrant(scope, read, write));
        }

        return new AuthorizationPolicy(text(root, "policyId"), policyVersion, profileId, profileVersion,
                header, publicPaths, roles);
    }

    private static void validateSinglePath(String value, SemanticProfileContext context) {
        SemanticPath path = semanticPath(value);
        for (String specificationId : context.supportedContentSpecificationIds()) {
            SemanticDefinition definition = context.resolver().resolve(List.of(specificationId), path).orElse(null);
            if (isResolvedSingle(definition, path)) return;
        }
        throw invalid("Unknown, unresolved, ambiguous, or non-single semantic path");
    }

    /** Accepts {@code *}, writable header fields and element paths that resolve to any element kind in the profile. */
    private static void validateFieldPath(String value, SemanticProfileContext context, boolean write) {
        if (FieldAccess.ALL.equals(value)) return;
        if (value.startsWith(FieldAccess.HEADER_PREFIX)) {
            if (write && WRITABLE_HEADER_FIELDS.contains(value.substring(FieldAccess.HEADER_PREFIX.length()))) return;
            throw invalid("Header paths are allowed only in write grants and for mutable header fields: " + value);
        }
        List<String> segments = List.of(value.split("\\.", -1));
        for (String segment : segments) {
            if (segment.isBlank() || segment.chars().allMatch(Character::isDigit)) {
                throw invalid("Numeric or malformed field path: " + value);
            }
        }
        // ponytail: a "*" segment is resolved as the profile's first repeated item; profiles without repeated
        // items at that position reject it.
        SemanticPath path = new SemanticPath(segments.stream().map(s -> s.equals(FieldAccess.ALL) ? "1" : s).toList());
        String last = segments.get(segments.size() - 1);
        for (String specificationId : context.supportedContentSpecificationIds()) {
            SemanticDefinition definition = context.resolver().resolve(List.of(specificationId), path).orElse(null);
            if (definition != null && definition.kind().isPresent()
                    && (last.equals(FieldAccess.ALL) || definition.elementId().filter(last::equals).isPresent())) return;
        }
        throw invalid("Unknown or unresolved field path: " + value);
    }

    private static ActorRole role(String name) {
        try {
            return ActorRole.valueOf(name);
        } catch (IllegalArgumentException exception) {
            throw invalid("Unknown role " + name);
        }
    }

    private static AccessScope scope(String name) {
        try {
            return AccessScope.valueOf(name);
        } catch (IllegalArgumentException exception) {
            throw invalid("Unknown scope " + name);
        }
    }

    static SemanticPath semanticPath(String value) {
        if (value == null || value.isBlank()) throw invalid("Semantic path is missing");
        String[] segments = value.split("\\.", -1);
        for (String segment : segments) {
            if (segment.isBlank() || segment.chars().allMatch(Character::isDigit)) {
                throw invalid("Numeric or malformed semantic path is not supported");
            }
        }
        return new SemanticPath(List.of(segments));
    }

    static boolean isResolvedSingle(SemanticDefinition definition, SemanticPath path) {
        return definition != null && definition.kind().filter(kind -> kind == DataElementKind.SINGLE).isPresent()
                && definition.elementId().filter(path.segments().get(path.segments().size() - 1)::equals).isPresent();
    }

    private static Set<String> strings(JsonNode parent, String field) {
        JsonNode node = parent.path(field);
        if (!node.isArray()) throw invalid(field + " must be an array");
        Set<String> values = new HashSet<>();
        for (JsonNode item : node) {
            if (!item.isTextual() || item.asText().isBlank() || !values.add(item.asText())) {
                throw invalid(field + " contains malformed or duplicate values");
            }
        }
        return Set.copyOf(values);
    }

    private static JsonNode object(JsonNode parent, String field) {
        JsonNode value = parent.path(field);
        if (!value.isObject()) throw invalid(field + " must be an object");
        return value;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (!value.isTextual() || value.asText().isBlank()) throw invalid("Missing " + field);
        return value.asText();
    }

    private static void fields(JsonNode node, Set<String> allowed, String where) {
        if (node == null || !node.isObject()) throw invalid(where + " must be an object");
        node.fieldNames().forEachRemaining(name -> {
            if (!allowed.contains(name)) throw invalid("Unknown " + where + " field " + name);
        });
        if (!node.fieldNames().hasNext()) throw invalid(where + " is empty");
    }

    private static IllegalArgumentException invalid(String message) {
        return new IllegalArgumentException("Invalid access policy: " + message);
    }
}
