package demo.registry.api.controller;
import dpp.registry.payloads.RegistryRecord;
import demo.registry.api.response.*;
import demo.registry.api.error.*;
import demo.registry.api.tracing.*;
import demo.registry.api.openapi.*;
import demo.registry.service.*;
import demo.registry.repository.*;
import demo.registry.repository.impl.memory.*;
import demo.registry.repository.impl.postgres.*;
import demo.registry.config.*;
import demo.registry.bootstrap.*;
import demo.registry.error.*;
import static demo.registry.api.openapi.RegistrySwaggerExamples.*;
import java.net.URI;
import dpp.registry.payloads.DppApiResponse;
import dpp.registry.payloads.DppStatusCode;
import dpp.registry.payloads.RegisterDppRequest;
import dpp.registry.payloads.RegisterDppResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import java.util.List;

@RestController
@RequestMapping(produces = MediaType.APPLICATION_JSON_VALUE)
class DppRegistryLookupController extends DppRegistryControllerSupport {
    DppRegistryLookupController(DppRegistryService registryService, ApiResponseFactory responseFactory) {
        super(registryService, responseFactory);
    }
    @Operation(
            summary = "Read registry metadata by registry id",
            description = "Returns mock registry metadata by registry record ID. The payload is metadata-only and never includes the full DPP document.",
            tags = "DPP Registry - Internal"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Registry record found", useReturnTypeSchema = true,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            examples = @ExampleObject(value = INTERNAL_LOOKUP_SUCCESS_EXAMPLE))),
            @ApiResponse(responseCode = "404", description = "Registry record not found",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = REGISTRY_NOT_FOUND_EXAMPLE))),
            @ApiResponse(responseCode = "500", description = "Unexpected registry error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INTERNAL_ERROR_EXAMPLE)))
    })
    @GetMapping(INTERNAL_PREFIX + "/dpps/{registryId}")
    ResponseEntity<DppApiResponse<RegistryRecord>> readByRegistryId(
            @Parameter(description = "Registry record ID. The example is seeded when the mock registry starts.",
                    example = SEEDED_REGISTRY_ID)
            @PathVariable String registryId) {
        return responseFactory.success(HttpStatus.OK, DppStatusCode.Success, registryService.readByRegistryId(registryId));
    }

    @Operation(summary = "List registered DPP IDs",
            description = "Internal/mock helper that lists DPP IDs registered in this metadata-only mock registry.",
            tags = "DPP Registry - Internal")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Registered DPP ids returned"),
            @ApiResponse(responseCode = "500", description = "Unexpected registry error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INTERNAL_ERROR_EXAMPLE)))
    })
    @GetMapping(INTERNAL_PREFIX + "/dpps")
    ResponseEntity<DppApiResponse<List<String>>> readAllRegisteredDppIds() {
        return responseFactory.success(HttpStatus.OK, DppStatusCode.Success, registryService.readAllRegisteredDppIds());
    }

    @Operation(
            summary = "Read registry metadata by DPP id",
            description = "Returns mock registry metadata for a DPP ID. The payload is metadata-only and never includes the full DPP document.",
            tags = "DPP Registry - Internal"
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Registry record found", useReturnTypeSchema = true,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            examples = @ExampleObject(value = INTERNAL_LOOKUP_SUCCESS_EXAMPLE))),
            @ApiResponse(responseCode = "404", description = "Registry record not found",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = REGISTRY_NOT_FOUND_EXAMPLE))),
            @ApiResponse(responseCode = "500", description = "Unexpected registry error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INTERNAL_ERROR_EXAMPLE)))
    })
    @GetMapping(INTERNAL_PREFIX + "/dpps/by-dpp-id/{dppId}")
    ResponseEntity<DppApiResponse<RegistryRecord>> readByDppId(
            @Parameter(description = "DPP ID registered in the mock registry. The example is seeded when the mock registry starts.",
                    example = SEEDED_REGISTRY_DPP_ID)
            @PathVariable String dppId) {
        return responseFactory.success(HttpStatus.OK, DppStatusCode.Success, registryService.readByDppId(dppId));
    }

}