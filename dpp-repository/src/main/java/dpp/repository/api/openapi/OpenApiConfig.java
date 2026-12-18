package dpp.repository.api.openapi;
import io.swagger.v3.oas.models.media.IntegerSchema;
import dpp.repository.api.response.*;
import dpp.repository.api.error.*;
import dpp.repository.api.tracing.*;
import dpp.repository.api.openapi.*;
import dpp.repository.service.*;
import dpp.repository.repository.*;
import dpp.repository.repository.impl.memory.*;
import dpp.repository.repository.impl.postgres.*;
import dpp.repository.profile.*;
import dpp.repository.security.*;
import dpp.repository.config.*;
import dpp.repository.bootstrap.*;
import dpp.repository.error.*;

import dppsdk.auth.AuthorizationPolicy;
import dppsdk.auth.SemanticProfileContext;
import dppsdk.core.semantic.SemanticPath;
import dppsdk.core.transport.json.DppJsonCodec;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.NumberSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.OAuthFlow;
import io.swagger.v3.oas.models.security.OAuthFlows;
import io.swagger.v3.oas.models.security.Scopes;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.math.BigDecimal;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

@Configuration
@OpenAPIDefinition(info = @Info(
        title = "DPP Demo Repository API",
        version = "1.0.0",
        description = "Local demo DPP repository service for interactive testing. Not a production repository service."
), tags = {
        @Tag(name = "DPP Repository - Life Cycle API",
                description = "Lifecycle operations for full DPP create, read, update, and delete behavior."),
        @Tag(name = "DPP Repository - Fine Granular API",
                description = "Fine-granular DPP element read and update operations."),
        @Tag(name = "DPP Repository - Internal",
                description = "Internal helpers used by the demo services and local diagnostics.")
})
public class OpenApiConfig {

    @Value("${dpp.repo.security.mode:secured}")
    private String securityMode;
    @Value("${dpp.repo.security.swagger.enabled:false}")
    private boolean swaggerEnabled;
    @Value("${dpp.repo.events.enabled:true}")
    private boolean eventsEnabled;
    @Value("${dpp.repo.security.local-demo:false}")
    private boolean localDemo;
    @Value("${dpp.repo.security.swagger.oauth.enabled:false}")
    private boolean swaggerOAuthEnabled;
    @Value("${dpp.repo.security.issuer:}")
    private String issuer;

    @Bean
    OpenApiCustomizer repositoryRequiredProperties(ObjectProvider<AuthorizationPolicy> policyProvider,
            SemanticProfileContext profile, Environment environment, ObjectMapper mapper, DppJsonCodec codec) {
        var examples = new RunnableSwaggerExamples(mapper, codec);
        return openApi -> {
            if (openApi.getComponents() == null) openApi.setComponents(new io.swagger.v3.oas.models.Components());
            var schemas = openApi.getComponents().getSchemas();
            if (schemas == null) {
                schemas = new LinkedHashMap<>();
                openApi.getComponents().setSchemas(schemas);
            }
            Schema<?> request = schemas.get("ReadDppIdsRequest");
            if (request != null) {
                request.setRequired(List.of("productIdentifiers"));
                describedProperty(request, "productIdentifiers", "Product IDs to match against active DPP records.").setMinItems(1);
                describedProperty(request, "limit", "Maximum number of matching DPP IDs to return; defaults to 50.").setMinimum(BigDecimal.ONE);
                describedProperty(request, "cursor", "Zero-based offset into the matching DPP IDs, encoded as a non-negative integer.").setPattern("^\\+?\\d+$");
            }

            schemas.forEach((name, schema) -> {
                if (name.startsWith("DppApiResponse")) {
                    var message = property(schema, "message");
                    if (message != null) {
                        message.setTypes(new LinkedHashSet<>(List.of("array", "null")));
                    }
                    if ("DppApiResponse".equals(name)) {
                        var payload = property(schema, "payload");
                        if (payload != null) {
                            payload.setType(null);
                        }
                    }
                }
            });

            if (schemas.containsKey("JsonNode")) {
                Schema<?> jsonNode = new Schema<>();
                jsonNode.setDescription("Any JSON value: object, array, string, number, boolean, or null.");
                schemas.put("JsonNode", jsonNode);
            }

            addResponsePayloadSchema(openApi, "CreateDppResponse", createDppResponseSchema());
            setResponseSchema(openApi, operation(openApi, "/v1/dpps", "post"), "201",
                    "DppApiResponseCreateDppResponse", "CreateDppResponse");

            addResponsePayloadSchema(openApi, "ReadDppIdsResponse", readDppIdsResponseSchema());
            setResponseSchema(openApi, operation(openApi, "/v1/dppsByProductIds", "post"), "200",
                    "DppApiResponseReadDppIdsResponse", "ReadDppIdsResponse");

            addResponsePayloadSchema(openApi, "DppLifecycleEventRecord", lifecycleEventSchema());
            ArraySchema events = new ArraySchema();
            events.setItems(reference("DppLifecycleEventRecord"));
            addResponsePayloadSchema(openApi, "LifecycleEventList", events);
            var eventsOperation = operation(openApi, "/internal/dpps/{dppId}/events", "get");
            setResponseSchema(openApi, eventsOperation, "200", "DppApiResponseLifecycleEventList", "LifecycleEventList");
            boolean required = "secured".equals(securityMode);
            AuthorizationPolicy policy = policyProvider.getIfAvailable();
            boolean secureDemo = required && swaggerEnabled && localDemo
                    && environment.acceptsProfiles(Profiles.of("secure-demo"));
            if (required) {
                secureSurface(openApi, policy, profile, secureDemo && swaggerOAuthEnabled, eventsEnabled);
            } else if (!eventsEnabled && eventsOperation != null) {
                eventsOperation.getResponses().addApiResponse("501",
                        new ApiResponse().description("Repository lifecycle events are disabled"));
            }
            boolean openDemo = !required && environment.acceptsProfiles(Profiles.of("demo-open"));
            if (openDemo || (secureDemo && policy != null && "synthetic-local-demo".equals(policy.policyId()))) {
                examples.apply(openApi, profile.profileId(), required, policy, eventsEnabled);
            }
        };
    }

    private static Schema<?> describedProperty(Schema<?> schema, String name, String description) {
        Schema<?> result = property(schema, name);
        if (result == null) throw new IllegalStateException("Missing OpenAPI property " + name);
        result.setDescription(description);
        return result;
    }

    private static Operation operation(OpenAPI openApi, String path, String method) {
        if (openApi.getPaths() == null || openApi.getPaths().get(path) == null) return null;
        var item = openApi.getPaths().get(path);
        return switch (method) {
            case "get" -> item.getGet();
            case "post" -> item.getPost();
            case "patch" -> item.getPatch();
            case "delete" -> item.getDelete();
            default -> null;
        };
    }

    private void secureSurface(OpenAPI openApi, AuthorizationPolicy policy, SemanticProfileContext profile,
            boolean oauthEnabled, boolean eventsEnabled) {
        if (openApi.getPaths() == null) return;
        if (!swaggerEnabled) { openApi.getPaths().clear(); return; }
        List<String> secured = List.of("/v1/dpps", "/v1/dpps/{dppId}",
                "/v1/dpps/{dppId}/elements/{elementIdPath}", "/v1/dppsByProductId/{productId}",
                "/v1/dppsByIdAndDate/{dppId}", "/v1/dppsByProductIds", "/internal/dpps",
                "/internal/dpps/{dppId}/events");
        openApi.getPaths().keySet().removeIf(path -> !path.equals("/health") && !secured.contains(path));
        if (openApi.getComponents() == null) openApi.setComponents(new io.swagger.v3.oas.models.Components());
        String securityScheme = "bearerAuth";
        if (oauthEnabled) {
            securityScheme = "demoAuthorization";
            String oidc = issuer + "/protocol/openid-connect";
            openApi.getComponents().addSecuritySchemes(securityScheme, new SecurityScheme()
                    .type(SecurityScheme.Type.OAUTH2)
                    .description("Sign in with a local demo account using Authorization Code and PKCE. "
                            + "The token's role and organization claims and the access policy determine Repository permissions.")
                    .flows(new OAuthFlows().authorizationCode(new OAuthFlow()
                            .authorizationUrl(oidc + "/auth").tokenUrl(oidc + "/token").scopes(new Scopes()))));
            openApi.setServers(List.of(new Server().url("/")));
        } else {
            openApi.getComponents().addSecuritySchemes(securityScheme, new SecurityScheme()
                    .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT"));
        }
        var healthGet = operation(openApi, "/health", "get");
        if (healthGet != null) healthGet.setSecurity(List.of());
        if (policy != null) {
            ObjectSchema data = new ObjectSchema();
            data.setProperties(new LinkedHashMap<>());
            data.setAdditionalProperties(false);
            for (String header : policy.publicHeaderPaths()) data.addProperty(header, new StringSchema());
            for (String semantic : policy.publicSemanticPaths()) {
                String[] segments = semantic.split("\\.");
                addDisclosurePath(data, segments, 0, disclosureValueSchema(profile, new SemanticPath(List.of(segments))));
            }
            ObjectSchema envelope = new ObjectSchema();
            envelope.addProperty("disclosureVersion", new StringSchema());
            envelope.addProperty("data", data);
            envelope.setRequired(List.of("disclosureVersion", "data"));
            envelope.setAdditionalProperties(false);
            openApi.getComponents().addSchemas("PublicDisclosureEnvelope", envelope);
        }
        var dppRead = operation(openApi, "/v1/dpps/{dppId}", "get");
        var create = operation(openApi, "/v1/dpps", "post");
        var fullUpdate = operation(openApi, "/v1/dpps/{dppId}", "patch");
        var delete = operation(openApi, "/v1/dpps/{dppId}", "delete");
        var leafUpdate = operation(openApi, "/v1/dpps/{dppId}/elements/{elementIdPath}", "patch");
        if (dppRead != null) {
            dppRead.setDescription("Without Authorization, returns the allowlisted public projection (PublicDisclosureEnvelope) as payload. "
                    + "With a valid bearer, returns the passport filtered to the fields the caller's roles may read, "
                    + "in compressed (default) or FULL representation. Invalid presented credentials return 401; "
                    + "a passport the caller may not read returns 404.");
        }
        if (create != null) {
            create.setDescription("Requires an OWN_ORGANIZATION role whose write grant covers every element. "
                    + "The submitted DPP's economicOperatorId must be one of the caller's organizations.");
        }
        if (fullUpdate != null) {
            fullUpdate.setDescription("Only fields covered by the caller's write grant may change; header fields "
                    + "need an explicit header.<field> grant. The validated update is written against the authorized revision.");
        }
        if (delete != null) {
            delete.setDescription("Requires an OWN_ORGANIZATION role with write access to all fields (*). "
                    + "The active DPP is soft-deleted with expected-version concurrency; history is retained.");
        }
        if (leafUpdate != null) {
            leafUpdate.setDescription("Updates one data element the caller can read completely. "
                    + "Only fields covered by the caller's write grant may change.");
            if (leafUpdate.getRequestBody() != null) {
                leafUpdate.getRequestBody().setDescription("Supply the replacement scalar in compressed form, or the "
                        + "expanded DataElement with unchanged metadata and a replacement scalar in FULL form.");
            }
        }
        addSecurityResponses(dppRead, true, securityScheme, "The access token carries no EN 18239 actor role");
        if (dppRead != null) {
            dppRead.setSecurity(List.of(new SecurityRequirement(), new SecurityRequirement().addList(securityScheme)));
            dppRead.getResponses().get("401").setDescription("Invalid access token when a bearer token is supplied");
        }
        addSecurityResponses(create, false, securityScheme,
                "No owning role covers the submitted organization and all of its elements");
        secureAdditionalOperation(openApi, "/v1/dpps/{dppId}", "patch", securityScheme,
                "Only fields covered by the caller's write grant may change.");
        secureAdditionalOperation(openApi, "/v1/dpps/{dppId}", "delete", securityScheme,
                "Requires an OWN_ORGANIZATION role with write access to all fields.");
        addSecurityResponses(leafUpdate, true, securityScheme,
                "The change touches fields outside the caller's write grant");
        secureAdditionalOperation(openApi, "/v1/dpps/{dppId}/elements/{elementIdPath}", "get",
                securityScheme, "Returns the element filtered to the caller's read grant; unreadable elements return 404.");
        secureAdditionalOperation(openApi, "/v1/dppsByProductId/{productId}", "get",
                securityScheme, "Returns the passport filtered to the caller's read grant. Unreadable and missing resources are concealed.");
        secureAdditionalOperation(openApi, "/v1/dppsByIdAndDate/{dppId}", "get",
                securityScheme, "Returns the historical version filtered to the caller's read grant.");
        secureAdditionalOperation(openApi, "/v1/dppsByProductIds", "post",
                securityScheme, "Requires an OWN_ORGANIZATION role with read access. Results include only the caller's organizations.");
        secureAdditionalOperation(openApi, "/internal/dpps", "get",
                securityScheme, "Requires an OWN_ORGANIZATION role with read access. Only IDs of the caller's organizations are returned.");
        secureAdditionalOperation(openApi, "/internal/dpps/{dppId}/events", "get",
                securityScheme, "Requires an OWN_ORGANIZATION role with read access to all fields.");
        if (!eventsEnabled) {
            var events = operation(openApi, "/internal/dpps/{dppId}/events", "get");
            if (events != null) events.getResponses().addApiResponse("501",
                    new ApiResponse().description("Repository lifecycle events are disabled"));
        }
    }

    private static void secureAdditionalOperation(OpenAPI openApi, String path, String method,
            String securityScheme, String description) {
        Operation operation = operation(openApi, path, method);
        if (operation == null) return;
        operation.setDescription(description);
        operation.setSecurity(List.of(new SecurityRequirement().addList(securityScheme)));
        if (operation.getResponses() == null) operation.setResponses(new io.swagger.v3.oas.models.responses.ApiResponses());
        operation.getResponses().addApiResponse("401", new io.swagger.v3.oas.models.responses.ApiResponse()
                .description("Missing or invalid access token"));
        operation.getResponses().addApiResponse("403", jsonErrorResponse(
                "The caller's roles do not grant this operation", "ClientForbidden", "ACCESS_DENIED",
                "Access denied by the configured Repository policy"));
        operation.getResponses().addApiResponse("404", jsonErrorResponse(
                "Resource is missing or concealed by organization policy", "ClientErrorResourceNotFound",
                "DPP_NOT_FOUND", "No DPP found"));
    }

    private static void addSecurityResponses(Operation operation, boolean canConcealMissingResource,
            String securityScheme, String forbiddenDescription) {
        if (operation == null) return;
        clearExamples(operation);
        operation.setSecurity(List.of(new SecurityRequirement().addList(securityScheme)));
        if (operation.getResponses() == null) operation.setResponses(new io.swagger.v3.oas.models.responses.ApiResponses());
        operation.getResponses().addApiResponse("401", new io.swagger.v3.oas.models.responses.ApiResponse()
                .description("Missing or invalid access token"));
        operation.getResponses().addApiResponse("403", jsonErrorResponse(forbiddenDescription,
                "ClientForbidden", "ACCESS_DENIED", "Access denied by the configured Repository policy"));
        if (canConcealMissingResource) {
            operation.getResponses().addApiResponse("404", jsonErrorResponse(
                    "Resource is missing or concealed by organization policy",
                    "ClientErrorResourceNotFound", "DPP_NOT_FOUND", "No DPP found"));
        }
    }

    private static io.swagger.v3.oas.models.responses.ApiResponse jsonErrorResponse(String description,
            String statusCode, String messageCode, String exampleText) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("messageType", "Error");
        message.put("text", exampleText);
        message.put("code", messageCode);
        message.put("correlationId", "demo-correlation-id");
        message.put("timestamp", "2026-11-30T00:00:00Z");
        Map<String, Object> example = new LinkedHashMap<>();
        example.put("statusCode", statusCode);
        example.put("payload", null);
        example.put("message", List.of(message));
        return new io.swagger.v3.oas.models.responses.ApiResponse().description(description)
                .content(new io.swagger.v3.oas.models.media.Content().addMediaType("application/json",
                        new io.swagger.v3.oas.models.media.MediaType().schema(reference("DppApiResponse"))
                                .example(example)));
    }

    private static void clearExamples(Operation operation) {
        if (operation.getRequestBody() != null && operation.getRequestBody().getContent() != null) {
            operation.getRequestBody().getContent().values().forEach(media -> {
                media.setExample(null);
                media.setExamples(null);
            });
        }
        if (operation.getResponses() != null) operation.getResponses().values().forEach(response -> {
            if (response.getContent() != null) response.getContent().values().forEach(media -> {
                media.setExample(null);
                media.setExamples(null);
            });
        });
    }

    private static Schema<?> disclosureValueSchema(SemanticProfileContext profile, SemanticPath path) {
        var types = profile.supportedContentSpecificationIds().stream()
                .flatMap(id -> profile.resolver().resolve(List.of(id), path).stream())
                .map(definition -> definition.valueDataTypeResolved()
                        ? definition.valueDataType().orElse("") : "")
                .distinct().toList();
        if (types.equals(List.of("xsd:boolean"))) return new BooleanSchema();
        if (types.equals(List.of("xsd:string"))) return new StringSchema();
        ComposedSchema scalar = new ComposedSchema();
        scalar.addAnyOfItem(new StringSchema());
        scalar.addAnyOfItem(new BooleanSchema());
        scalar.addAnyOfItem(new NumberSchema());
        return scalar;
    }

    private static void addDisclosurePath(ObjectSchema parent, String[] segments, int index, Schema<?> valueSchema) {
        if (index >= segments.length) return;
        Schema<?> child = (Schema<?>) parent.getProperties().get(segments[index]);
        if (index == segments.length - 1) {
            if (child == null) parent.addProperty(segments[index], valueSchema);
            return;
        }
        ObjectSchema nested;
        if (child instanceof ObjectSchema existing) nested = existing;
        else { nested = new ObjectSchema(); nested.setProperties(new LinkedHashMap<>()); nested.setAdditionalProperties(false); parent.addProperty(segments[index], nested); }
        addDisclosurePath(nested, segments, index + 1, valueSchema);
    }

    private static Schema<?> createDppResponseSchema() {
        ObjectSchema schema = new ObjectSchema();
        schema.addProperty("digitalProductPassportId", new StringSchema());
        schema.setRequired(List.of("digitalProductPassportId"));
        return schema;
    }

    private static Schema<?> readDppIdsResponseSchema() {
        ObjectSchema schema = new ObjectSchema();
        ArraySchema ids = new ArraySchema();
        ids.setItems(new StringSchema());
        schema.addProperty("dppIdentifiers", ids);
        StringSchema nextCursor = new StringSchema();
        nextCursor.setTypes(new LinkedHashSet<>(List.of("string", "null")));
        schema.addProperty("nextCursor", nextCursor);
        schema.setRequired(List.of("dppIdentifiers", "nextCursor"));
        return schema;
    }

    private static Schema<?> lifecycleEventSchema() {
        ObjectSchema schema = new ObjectSchema();
        schema.addProperty("eventId", new StringSchema());
        schema.addProperty("dppId", new StringSchema());
        IntegerSchema versionNo = new IntegerSchema();
        versionNo.setFormat("int64");
        versionNo.setNullable(true);
        schema.addProperty("versionNo", versionNo);
        StringSchema operationId = new StringSchema();
        operationId.setNullable(true);
        schema.addProperty("operationId", operationId);
        StringSchema eventType = new StringSchema();
        eventType.setEnum(List.of("DPP_CREATED", "DPP_UPDATED", "DATA_ELEMENT_UPDATED", "DPP_DELETED"));
        schema.addProperty("eventType", eventType);
        StringSchema occurredAt = new StringSchema();
        occurredAt.setFormat("date-time");
        schema.addProperty("occurredAt", occurredAt);
        schema.addProperty("data", new Schema<>());
        schema.setRequired(List.of("eventId", "dppId", "eventType", "occurredAt"));
        return schema;
    }

    private static void addResponsePayloadSchema(OpenAPI openApi, String name, Schema<?> payload) {
        openApi.getComponents().addSchemas(name, payload);
    }

    private static void setResponseSchema(OpenAPI openApi, Operation operation, String responseCode,
            String wrapperName, String payloadName) {
        ComposedSchema response = new ComposedSchema();
        response.addAllOfItem(reference("DppApiResponse"));
        ObjectSchema payloadOverride = new ObjectSchema();
        payloadOverride.addProperty("payload", reference(payloadName));
        response.addAllOfItem(payloadOverride);
        openApi.getComponents().addSchemas(wrapperName, response);
        if (operation == null || operation.getResponses() == null || operation.getResponses().get(responseCode) == null
                || operation.getResponses().get(responseCode).getContent() == null
                || operation.getResponses().get(responseCode).getContent().get("application/json") == null) return;
        operation.getResponses().get(responseCode).getContent().get("application/json").setSchema(reference(wrapperName));
    }

    private static Schema<?> reference(String name) {
        Schema<Object> schema = new Schema<>();
        schema.set$ref("#/components/schemas/" + name);
        return schema;
    }

    private static Schema<?> property(Schema<?> schema, String name) {
        return schema == null || schema.getProperties() == null ? null : (Schema<?>) schema.getProperties().get(name);
    }
}
