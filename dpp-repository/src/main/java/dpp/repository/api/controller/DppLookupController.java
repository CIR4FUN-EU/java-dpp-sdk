package dpp.repository.api.controller;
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
import static dpp.repository.api.openapi.RepoSwaggerExamples.*;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dpp.repo.payloads.CreateDppResponse;
import dpp.repo.payloads.DppApiResponse;
import dpp.repo.payloads.DppStatusCode;
import dpp.repo.payloads.DppRepresentation;
import dpp.repo.payloads.ReadDppIdsRequest;
import dpp.repo.payloads.ReadDppIdsResponse;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;

@RestController
@RequestMapping(produces = MediaType.APPLICATION_JSON_VALUE)
class DppLookupController extends DppRepoControllerSupport {
    DppLookupController(DppRepoService repoService, ApiResponseFactory responseFactory) {
        super(repoService, responseFactory);
    }
    @Operation(summary = "Read active DPP by product ID",
            description = "Returns the active DPP associated with the supplied unique product ID, compressed by default or full when representation=full.",
            tags = "DPP Repository - Life Cycle API")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "DPP found",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = {
                                    @ExampleObject(name = "Default compressed representation", value = COMPRESSED_SUCCESS_EXAMPLE),
                                    @ExampleObject(name = "Full representation", value = FULL_SUCCESS_EXAMPLE)
                            })),
            @ApiResponse(responseCode = "400", description = "Invalid representation",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INVALID_REPRESENTATION_EXAMPLE))),
            @ApiResponse(responseCode = "404", description = "Product has no active DPP",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = PRODUCT_NOT_FOUND_EXAMPLE))),
            @ApiResponse(responseCode = "405", description = "HTTP method is not allowed",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = METHOD_NOT_ALLOWED_EXAMPLE))),
            @ApiResponse(responseCode = "500", description = "Unexpected repository error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INTERNAL_ERROR_EXAMPLE)))
    })
    @GetMapping(API_PREFIX + "/dppsByProductId/{productId}")
    ResponseEntity<DppApiResponse<JsonNode>> readByProductId(
            @Parameter(description = "Unique product ID, for example a GTIN. The example is seeded when the demo repo starts.",
                    example = SEEDED_PRODUCT_ID)
            @PathVariable String productId,
            @Parameter(description = "Response representation. Omitted values default to compressed.",
                    schema = @Schema(allowableValues = {"compressed", "full"}, defaultValue = "compressed"),
                    example = "compressed")
            @RequestParam(value = "representation", required = false) String representation,
            @AuthenticationPrincipal Jwt jwt) {
        return responseFactory.success(HttpStatus.OK, DppStatusCode.Success,
                repoService.readByProductIdRequest(productId, parseRepresentation(representation), jwt));
    }

    @Operation(summary = "Read historical DPP snapshot by DPP ID and date",
            description = "Returns the repository snapshot active at the requested UTC instant, compressed by default or full when representation=full.",
            tags = "DPP Repository - Life Cycle API")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Historical snapshot found",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = HISTORICAL_COMPRESSED_SUCCESS_EXAMPLE))),
            @ApiResponse(responseCode = "400", description = "Invalid date or representation parameter",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INVALID_DATE_EXAMPLE))),
            @ApiResponse(responseCode = "404", description = "No matching snapshot found",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = DPP_VERSION_NOT_FOUND_EXAMPLE))),
            @ApiResponse(responseCode = "405", description = "HTTP method is not allowed",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = METHOD_NOT_ALLOWED_EXAMPLE))),
            @ApiResponse(responseCode = "500", description = "Unexpected repository error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INTERNAL_ERROR_EXAMPLE)))
    })
    @GetMapping(API_PREFIX + "/dppsByIdAndDate/{dppId}")
    ResponseEntity<DppApiResponse<JsonNode>> readByIdAndDate(
            @Parameter(description = "DPP ID whose historical snapshot should be resolved.",
                    example = PostmanSeedData.HISTORICAL_SWAGGER_DPP_ID)
            @PathVariable String dppId,
            @Parameter(description = "UTC ISO-8601 instant used for historical snapshot lookup.",
                    schema = @Schema(type = "string", format = "date-time"),
                    example = PostmanSeedData.HISTORICAL_SWAGGER_QUERY_AT)
            @RequestParam("date") String date,
            @Parameter(description = "Response representation. Omitted values default to compressed.",
                    schema = @Schema(allowableValues = {"compressed", "full"}, defaultValue = "compressed"),
                    example = "compressed")
            @RequestParam(value = "representation", required = false) String representation,
            @AuthenticationPrincipal Jwt jwt
    ) {
        // Snapshot lookup is based on repository history, not on any version fields inside the DPP document.
        return responseFactory.success(HttpStatus.OK, DppStatusCode.Success,
                repoService.readVersionByDppIdAndDateRequest(dppId, date,
                        parseRepresentation(representation), jwt));
    }

    @Operation(summary = "Find DPPs by product IDs",
            description = "Returns the IDs of active DPPs matching the supplied product IDs. Supports optional limit and cursor pagination. The example product ID is seeded when the demo repo starts.",
            tags = "DPP Repository - Life Cycle API")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true,
            description = "Unique product IDs to match against active DPP records, plus optional limit and cursor. `productIdentifiers` is required and must contain at least one item.",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ReadDppIdsRequest.class),
                    examples = @ExampleObject(name = "Batch product lookup", value = READ_IDS_EXAMPLE))
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Matching DPP IDs returned", useReturnTypeSchema = true,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            examples = @ExampleObject(value = READ_IDS_SUCCESS_EXAMPLE))),
            @ApiResponse(responseCode = "400", description = "Invalid request, limit, cursor, or product id list",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = EMPTY_PRODUCT_IDENTIFIERS_EXAMPLE))),
            @ApiResponse(responseCode = "405", description = "HTTP method is not allowed",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = METHOD_NOT_ALLOWED_EXAMPLE))),
            @ApiResponse(responseCode = "500", description = "Unexpected repository error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INTERNAL_ERROR_EXAMPLE)))
    })
    @PostMapping(value = API_PREFIX + "/dppsByProductIds", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<DppApiResponse<ReadDppIdsResponse>> readIdsByProductIds(
            @RequestBody ReadDppIdsRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return responseFactory.success(HttpStatus.OK, DppStatusCode.Success,
                repoService.readIdsByProductIdsRequest(request, jwt));
    }

}
