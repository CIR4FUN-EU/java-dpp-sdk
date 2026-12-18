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
import org.springframework.http.HttpHeaders;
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
import jakarta.servlet.http.HttpServletRequest;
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
class DppLifecycleController extends DppRepoControllerSupport {
    DppLifecycleController(DppRepoService repoService, ApiResponseFactory responseFactory) {
        super(repoService, responseFactory);
    }
    @Operation(
            summary = "Create a DPP",
            description = "Stores EN 18223 compressed JSON by default or expanded JSON when representation=full, and returns the created DPP ID.",
            tags = "DPP Repository - Life Cycle API"
    )
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true,
            description = "DPP JSON in the selected representation, decoded and validated through the SDK.",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = Object.class),
                    examples = @ExampleObject(name = "Full DPP JSON", value = CREATE_DPP_EXAMPLE))
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "DPP created", useReturnTypeSchema = true,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            examples = @ExampleObject(value = CREATE_DPP_SUCCESS_EXAMPLE))),
            @ApiResponse(responseCode = "400", description = "Invalid DPP or malformed JSON",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = ERROR_EXAMPLE))),
            @ApiResponse(responseCode = "409", description = "DPP ID or unique product ID already exists",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = DPP_CONFLICT_EXAMPLE))),
            @ApiResponse(responseCode = "405", description = "HTTP method is not allowed",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = METHOD_NOT_ALLOWED_EXAMPLE))),
            @ApiResponse(responseCode = "500", description = "Unexpected repository error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INTERNAL_ERROR_EXAMPLE)))
    })
    @PostMapping(value = API_PREFIX + "/dpps", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<DppApiResponse<CreateDppResponse>> create(
            @RequestBody String jsonPayload,
            @Parameter(description = "Request representation. Omission means compressed.",
                    schema = @Schema(allowableValues = {"compressed", "full"}, defaultValue = "compressed"))
            @RequestParam(value = "representation", required = false) String representation,
            @AuthenticationPrincipal Jwt jwt) {
        return responseFactory.success(HttpStatus.CREATED, DppStatusCode.SuccessCreated,
                repoService.createRequest(jsonPayload, parseRepresentation(representation), jwt));
    }

    @Operation(summary = "Read a DPP by ID",
            description = "Without an Authorization header, returns only the approved public disclosure. With a valid bearer token, returns the DPP filtered to the fields the caller's EN 18239 roles may read, in full or compressed representation. An invalid token returns 401; a DPP the caller may not read returns 404.",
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
            @ApiResponse(responseCode = "401", description = "Presented bearer token is invalid"),
            @ApiResponse(responseCode = "403", description = "The authenticated actor does not have access to this DPP"),
            @ApiResponse(responseCode = "404", description = "DPP not found",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = NOT_FOUND_EXAMPLE))),
            @ApiResponse(responseCode = "405", description = "HTTP method is not allowed",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = METHOD_NOT_ALLOWED_EXAMPLE))),
            @ApiResponse(responseCode = "500", description = "Unexpected repository error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INTERNAL_ERROR_EXAMPLE)))
    })
    @GetMapping(API_PREFIX + "/dpps/{dppId}")
    ResponseEntity<DppApiResponse<JsonNode>> readById(
            @Parameter(description = "DPP ID to read. The example is seeded when the demo repo starts.",
                    example = SEEDED_DPP_ID)
            @PathVariable String dppId,
            @Parameter(description = "Response representation for authenticated reads. Anonymous requests return only the allowlisted public projection regardless of this value. Omitted values default to compressed.",
                    schema = @Schema(allowableValues = {"compressed", "full"}, defaultValue = "compressed"),
                    example = "compressed")
            @RequestParam(value = "representation", required = false) String representation,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request) {
        return responseFactory.success(HttpStatus.OK, DppStatusCode.Success,
                repoService.readByIdRequest(dppId, parseRepresentation(representation), jwt,
                        request.getHeader(HttpHeaders.AUTHORIZATION) != null));
    }

    @Operation(summary = "Patch a DPP",
            description = "Applies a JSON Merge Patch in the selected representation and returns the updated DPP in that representation.",
            tags = "DPP Repository - Life Cycle API")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true,
            description = "JSON Merge Patch object. DPP id, product id and economic operator are immutable in secured mode.",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = Object.class),
                    examples = @ExampleObject(name = "Merge patch", value = MERGE_PATCH_EXAMPLE))
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "DPP updated",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = FULL_SUCCESS_EXAMPLE))),
            @ApiResponse(responseCode = "400", description = "Invalid patch, immutable-field change, or validation failure",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INVALID_PATCH_EXAMPLE))),
            @ApiResponse(responseCode = "404", description = "DPP not found",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = NOT_FOUND_EXAMPLE))),
            @ApiResponse(responseCode = "409", description = "Concurrent DPP version conflict",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = VERSION_CONFLICT_EXAMPLE))),
            @ApiResponse(responseCode = "405", description = "HTTP method is not allowed",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = METHOD_NOT_ALLOWED_EXAMPLE))),
            @ApiResponse(responseCode = "500", description = "Unexpected repository error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INTERNAL_ERROR_EXAMPLE)))
    })
    @PatchMapping(value = API_PREFIX + "/dpps/{dppId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<DppApiResponse<JsonNode>> update(
            @Parameter(description = "DPP ID to patch. In secured mode, use the ID returned by `POST /v1/dpps`.",
                    example = SEEDED_DPP_ID)
            @PathVariable String dppId,
            @RequestBody String patchJson,
            @Parameter(description = "Request/response representation. Omission means compressed.",
                    schema = @Schema(allowableValues = {"compressed", "full"}, defaultValue = "compressed"))
            @RequestParam(value = "representation", required = false) String representation,
            @AuthenticationPrincipal Jwt jwt) {
        return responseFactory.success(HttpStatus.OK, DppStatusCode.Success,
                repoService.updateByIdRequest(dppId, patchJson, parseRepresentation(representation), jwt));
    }

    @Operation(summary = "Delete an active DPP",
            description = "Soft-deletes the active DPP while preserving lifecycle history and historical snapshots.",
            tags = "DPP Repository - Life Cycle API")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "DPP soft-deleted; no response body", content = @Content),
            @ApiResponse(responseCode = "404", description = "DPP not found",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = NOT_FOUND_EXAMPLE))),
            @ApiResponse(responseCode = "409", description = "Concurrent DPP version conflict",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = VERSION_CONFLICT_EXAMPLE))),
            @ApiResponse(responseCode = "405", description = "HTTP method is not allowed",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = METHOD_NOT_ALLOWED_EXAMPLE))),
            @ApiResponse(responseCode = "500", description = "Unexpected repository error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INTERNAL_ERROR_EXAMPLE)))
    })
    @DeleteMapping(API_PREFIX + "/dpps/{dppId}")
    ResponseEntity<DppApiResponse<Void>> delete(
            @Parameter(description = "DPP ID to soft-delete. This example is seeded only for DELETE so the read/query examples stay queryable.",
                    example = PostmanSeedData.DELETE_EXAMPLE_DPP_ID)
            @PathVariable String dppId,
            @AuthenticationPrincipal Jwt jwt) {
        // Deletes are soft deletes so lifecycle history and historical snapshots remain queryable.
        repoService.deleteByIdRequest(dppId, jwt);
        return responseFactory.successNoContent();
    }

}
