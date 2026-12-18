package dpp.repository.api.openapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dpp.repository.bootstrap.PostmanSeedData;
import dppsdk.auth.AuthorizationPolicy;
import dppsdk.core.model.DigitalProductPassport;
import dppsdk.core.transport.json.DppJsonCodec;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;

import java.util.LinkedHashMap;

import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Builds synthetic request inputs for the selected local demo profile. */
final class RunnableSwaggerExamples {
    private static final String PASSPORT = "/v1/dpps/{dppId}";
    private static final String ELEMENT = PASSPORT + "/elements/{elementIdPath}";
    private static final String WALKTHROUGH = " Run Create first, using the generated synthetic passport. "
            + "This input uses that passport's ID. Reload Swagger for new IDs.";

    private final ObjectMapper mapper;
    private final DppJsonCodec codec;

    RunnableSwaggerExamples(ObjectMapper mapper, DppJsonCodec codec) {
        this.mapper = mapper;
        this.codec = codec;
    }

    void apply(OpenAPI api, String profile, boolean required, AuthorizationPolicy policy, boolean eventsEnabled) {
        if (api.getPaths() == null) return;
        String id = UUID.randomUUID().toString();
        var passport = PostmanSeedData.createSwaggerDpp(profile, id, syntheticGtin());
        var create = api.getPaths().get("/v1/dpps").getPost();
        body(create, expanded(passport));
        parameter(create, "representation", "full");
        create.setDescription(create.getDescription() + " The expanded body uses representation=full. "
                + "Reload Swagger to generate a fresh example.");

        var passportPath = api.getPaths().get(PASSPORT);
        var elementPath = api.getPaths().get(ELEMENT);
        responseExample(passportPath.getGet(), passport);
        boolean furniture = "dpp4fun".equals(profile);
        String selector = furniture ? PostmanSeedData.BRAND_PATH : PostmanSeedData.CORE_EXAMPLE_PATH;
        if (required) {
            var update = elementPath.getPatch();
            String updatePath = furniture ? "nameplate.brand" : "label";
            if (policy != null && policy.roles().values().stream().flatMap(grant -> grant.write().stream())
                    .anyMatch(path -> path.equals("*") || updatePath.equals(path) || updatePath.startsWith(path + "."))) {
                leaf(update, PostmanSeedData.DPP_ID, selector, furniture);
            } else {
                parameter(update, "elementIdPath", null);
                parameter(update, "dppId", null);
                update.setDescription(update.getDescription() + " This policy has no runnable demo update example.");
            }
        } else {
            leaf(elementPath.getPatch(), id,
                    furniture ? PostmanSeedData.BRAND_PATH : PostmanSeedData.CORE_EXAMPLE_PATH, furniture);
            parameter(elementPath.getGet(), "elementIdPath",
                    furniture ? PostmanSeedData.BRAND_PATH : PostmanSeedData.CORE_EXAMPLE_PATH);
        }

        var fullPatch = passportPath.getPatch();
        body(fullPatch, mapper.createObjectNode().put("dppStatus", "retired"));
        parameter(fullPatch, "representation", "full");
        walkthrough(fullPatch, id);
        walkthrough(passportPath.getDelete(), id);

        var product = api.getPaths().get("/v1/dppsByProductId/{productId}").getGet();
        parameter(product, "productId", PostmanSeedData.PRODUCT_ID);
        body(api.getPaths().get("/v1/dppsByProductIds").getPost(), mapper.createObjectNode()
                .set("productIdentifiers", mapper.createArrayNode().add(PostmanSeedData.PRODUCT_ID)));
        parameter(api.getPaths().get("/v1/dppsByIdAndDate/{dppId}").getGet(), "dppId",
                PostmanSeedData.HISTORICAL_SWAGGER_DPP_ID);
        parameter(api.getPaths().get("/v1/dppsByIdAndDate/{dppId}").getGet(), "date",
                PostmanSeedData.HISTORICAL_SWAGGER_QUERY_AT);
        parameter(api.getPaths().get("/internal/dpps/{dppId}/events").getGet(), "dppId",
                PostmanSeedData.DPP_ID);
        parameter(api.getPaths().get(ELEMENT).getGet(), "dppId", PostmanSeedData.DPP_ID);
        var events = api.getPaths().get("/internal/dpps/{dppId}/events").getGet();
        if (!eventsEnabled) {
            events.getResponses().remove("200");
            events.setDescription("Lifecycle event recording is disabled. This request returns HTTP 501.");
        }
    }

    private void leaf(Operation operation, String id, String selector, boolean furniture) {
        body(operation, mapper.getNodeFactory().textNode(furniture ? "Updated Cir4Fun" : "Updated chair label"));
        parameter(operation, "representation", "compressed");
        parameter(operation, "elementIdPath", selector);
        parameter(operation, "dppId", id);
        if (PostmanSeedData.DPP_ID.equals(id)) {
            operation.setDescription(operation.getDescription() + " This example targets the bundled synthetic DPP, "
                    + "so any role whose write grant covers this field can try the update without creating a DPP.");
        } else {
            operation.setDescription(operation.getDescription() + WALKTHROUGH);
        }
    }

    private static void walkthrough(Operation operation, String id) {
        parameter(operation, "dppId", id);
        operation.setDescription(operation.getDescription() + WALKTHROUGH);
    }

    private ObjectNode expanded(DigitalProductPassport passport) {
        try {
            return (ObjectNode) mapper.readTree(codec.toExpandedJson(passport));
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Could not build the Swagger demo passport", exception);
        }
    }

    private void body(Operation operation, Object value) {
        var media = operation.getRequestBody().getContent().get("application/json");
        media.setExamples(null);
        // OpenAPI 3.2 is serialized by Jackson 3 while the DPP codec still
        // produces Jackson 2 tree nodes. Convert them to plain JSON values
        // before attaching them to the OpenAPI model.
        media.setExample(mapper.convertValue(value, Object.class));
    }

    private void responseExample(Operation operation, DigitalProductPassport passport) {
        var response = operation.getResponses().get("200");
        if (response == null || response.getContent() == null) return;
        var media = response.getContent().get("application/json");
        if (media == null) return;
        ObjectNode example = mapper.createObjectNode();
        example.put("statusCode", "Success");
        example.set("payload", expanded(passport));
        example.putNull("message");
        var examples = media.getExamples();
        if (examples == null) {
            examples = new LinkedHashMap<>();
            media.setExamples(examples);
        }
        examples.put("Runnable complete representation", new Example()
                .summary("Synthetic authorized complete DPP response")
                .value(mapper.convertValue(example, Object.class)));
    }

    private static void parameter(Operation operation, String name, String example) {
        operation.getParameters().stream().filter(value -> name.equals(value.getName())).findFirst()
                .ifPresent(value -> value.setExample(example));
    }

    private static String syntheticGtin() {
        String digits = String.format(Locale.ROOT, "04%011d", ThreadLocalRandom.current().nextLong(100_000_000_000L));
        int sum = 0;
        for (int i = 0; i < digits.length(); i++) {
            sum += (digits.charAt(i) - '0') * (i % 2 == 0 ? 3 : 1);
        }
        return digits + (10 - sum % 10) % 10;
    }
}
