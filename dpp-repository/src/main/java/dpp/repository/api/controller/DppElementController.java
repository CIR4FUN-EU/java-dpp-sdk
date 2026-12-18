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
class DppElementController extends DppRepoControllerSupport {
    DppElementController(DppRepoService repoService, ApiResponseFactory responseFactory) {
        super(repoService, responseFactory);
    }
    @Operation(summary = "Read a fine-granular DPP element",
            description = "Reads one DataElement in compressed form by default or expanded form when representation=full. Supports the bounded singular JSONPath subset: $, dot members, quoted bracket members, and non-negative indexes. Malformed paths return 400; unsupported RFC features return a bodyless 501.",
            tags = "DPP Repository - Fine Granular API")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Element returned",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = {
                                    @ExampleObject(name = "Default compressed representation", value = ELEMENT_READ_COMPRESSED_SUCCESS_EXAMPLE),
                                    @ExampleObject(name = "Full representation", value = ELEMENT_READ_FULL_SUCCESS_EXAMPLE)
                            })),
            @ApiResponse(responseCode = "400", description = "Malformed elementIdPath",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INVALID_ELEMENT_PATH_EXAMPLE))),
            @ApiResponse(responseCode = "404", description = "DPP or selected data element not found",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = ELEMENT_NOT_FOUND_EXAMPLE))),
            @ApiResponse(responseCode = "501", description = "Valid RFC 9535 feature outside the bounded singular subset", content = @Content),
            @ApiResponse(responseCode = "405", description = "HTTP method is not allowed",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = METHOD_NOT_ALLOWED_EXAMPLE))),
            @ApiResponse(responseCode = "500", description = "Unexpected repository error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INTERNAL_ERROR_EXAMPLE)))
    })
    @GetMapping(API_PREFIX + "/dpps/{dppId}/elements/{elementIdPath}")
    ResponseEntity<DppApiResponse<JsonNode>> readDataElement(
            @Parameter(description = "DPP ID to read from. The example is seeded when the demo repo starts.",
                    example = SEEDED_DPP_ID)
            @PathVariable String dppId,
            @Parameter(description = "Bounded singular JSONPath selecting a complete canonical serialized DataElement.",
                    example = "$.elements[1].elements[7]")
            @PathVariable String elementIdPath,
            @Parameter(description = "Response representation. Omission means compressed.",
                    schema = @Schema(allowableValues = {"compressed", "full"}, defaultValue = "compressed"))
            @RequestParam(value = "representation", required = false) String representation,
            @AuthenticationPrincipal Jwt jwt
    ) {
        // Evaluation is intentionally limited to singular JSONPath selectors in the service layer.
        return responseFactory.success(HttpStatus.OK, DppStatusCode.Success,
                repoService.readDataElementRequest(dppId, elementIdPath,
                        parseRepresentation(representation), jwt));
    }

    @Operation(summary = "Patch a fine-granular DPP element",
            description = "Updates one DataElement in compressed form by default or expanded form when representation=full. The resulting complete DPP is validated before persistence. Optional information can be removed using JSON Merge Patch nulls. Unsupported RFC JSONPath features return a bodyless 501.",
            tags = "DPP Repository - Fine Granular API")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true,
            description = "The JSON value follows the selected representation: compressed by default, or an expanded DataElement object when representation=full. Merge Patch may amend or remove optional information; the resulting element and DPP must validate.",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema,
                    examples = {
                            @ExampleObject(name = "Default compressed value", value = DATA_ELEMENT_COMPRESSED_UPDATE_EXAMPLE),
                            @ExampleObject(name = "Expanded DataElement (set representation=full)", value = DATA_ELEMENT_UPDATE_EXAMPLE)
                    })
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Element updated",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = {
                                    @ExampleObject(name = "Default compressed representation", value = ELEMENT_UPDATE_COMPRESSED_SUCCESS_EXAMPLE),
                                    @ExampleObject(name = "Full representation", value = ELEMENT_UPDATE_FULL_SUCCESS_EXAMPLE)
                            })),
            @ApiResponse(responseCode = "400", description = "Malformed elementIdPath, root replacement, or invalid payload",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INVALID_ELEMENT_PATH_EXAMPLE))),
            @ApiResponse(responseCode = "404", description = "DPP or selected data element not found",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = ELEMENT_NOT_FOUND_EXAMPLE))),
            @ApiResponse(responseCode = "501", description = "Valid RFC 9535 feature outside the bounded singular subset", content = @Content),
            @ApiResponse(responseCode = "405", description = "HTTP method is not allowed",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = METHOD_NOT_ALLOWED_EXAMPLE))),
            @ApiResponse(responseCode = "409", description = "Concurrent DPP version conflict",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = VERSION_CONFLICT_EXAMPLE))),
            @ApiResponse(responseCode = "500", description = "Unexpected repository error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INTERNAL_ERROR_EXAMPLE)))
    })
    @PatchMapping(value = API_PREFIX + "/dpps/{dppId}/elements/{elementIdPath}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<DppApiResponse<JsonNode>> updateDataElement(
            @Parameter(description = "DPP ID to update. Use the seeded example or the ID returned by `POST /v1/dpps`.",
                    example = SEEDED_DPP_ID)
            @PathVariable String dppId,
            @Parameter(description = "Bounded RFC 9535-compatible singular JSONPath over the canonical DPP JSON document.",
                    example = "$.elements[1].elements[7]")
            @PathVariable String elementIdPath,
            @Parameter(description = "Request/response representation. Omission means compressed.",
                    schema = @Schema(allowableValues = {"compressed", "full"}, defaultValue = "compressed"))
            @RequestParam(value = "representation", required = false) String representation,
            @RequestBody JsonNode dataElement,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return responseFactory.success(HttpStatus.OK, DppStatusCode.Success,
                repoService.updateDataElementRequest(dppId, elementIdPath, dataElement,
                        parseRepresentation(representation), jwt));
    }

}
