package dpp.repository.api.controller;
import dppsdk.core.lifecycle.DppLifecycleEventRecord;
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
class InternalDppController extends DppRepoControllerSupport {
    InternalDppController(DppRepoService repoService, ApiResponseFactory responseFactory) {
        super(repoService, responseFactory);
    }
    @Operation(summary = "Read all active DPP IDs",
            description = "Internal demo helper endpoint that lists the IDs of all currently active DPPs in the local repository.",
            tags = "DPP Repository - Internal")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Active DPP ids returned"),
            @ApiResponse(responseCode = "500", description = "Unexpected repository error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INTERNAL_ERROR_EXAMPLE)))
    })
    @GetMapping(INTERNAL_PREFIX + "/dpps")
    ResponseEntity<DppApiResponse<List<String>>> readAllActiveDppIds(@AuthenticationPrincipal Jwt jwt) {
        return responseFactory.success(HttpStatus.OK, DppStatusCode.Success,
                repoService.readAllActiveDppIdsRequest(jwt));
    }

    @Operation(summary = "Read DPP lifecycle events",
            description = "Returns lifecycle events recorded by the local demo repository for the requested DPP.",
            tags = "DPP Repository - Internal")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Lifecycle events returned", useReturnTypeSchema = true,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            examples = @ExampleObject(value = EVENTS_SUCCESS_EXAMPLE))),
            @ApiResponse(responseCode = "404", description = "DPP not found",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = NOT_FOUND_EXAMPLE))),
            @ApiResponse(responseCode = "500", description = "Unexpected repository error",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DppApiResponse.class),
                            examples = @ExampleObject(value = INTERNAL_ERROR_EXAMPLE)))
    })
    @GetMapping(INTERNAL_PREFIX + "/dpps/{dppId}/events")
    ResponseEntity<DppApiResponse<List<DppLifecycleEventRecord>>> readEvents(
            @Parameter(description = "DPP ID whose lifecycle events should be returned.",
                    example = SEEDED_DPP_ID)
            @PathVariable String dppId, @AuthenticationPrincipal Jwt jwt) {
        return responseFactory.success(HttpStatus.OK, DppStatusCode.Success,
                repoService.readEventsRequest(dppId, jwt));
    }

}
