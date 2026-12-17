package demo.registry.api.controller;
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

abstract class DppRegistryControllerSupport {
    protected static final String INTERNAL_PREFIX = "/internal";
    protected static final String SEEDED_REGISTRY_ID = PostmanSeedData.REGISTRY_ID;
    protected static final String SEEDED_REGISTRY_DPP_ID = PostmanSeedData.DPP_ID;
    protected final DppRegistryService registryService;
    protected final ApiResponseFactory responseFactory;

    DppRegistryControllerSupport(DppRegistryService registryService, ApiResponseFactory responseFactory) {
        this.registryService = registryService;
        this.responseFactory = responseFactory;
    }
}
