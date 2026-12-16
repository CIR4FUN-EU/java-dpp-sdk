package demo.registry.api.openapi;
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

public final class RegistrySwaggerExamples {

    public static final String REGISTER_DPP_EXAMPLE = """
            {
              "uniqueProductIdentifier": "04012345678901",
              "digitalProductPassportId": "49192c87-20c8-4b6f-88de-48b56ca4c211",
              "uniqueEconomicOperatorIdentifier": "operator-123",
              "dppApiEndpoint": "http://localhost:8080"
            }
            """;
    public static final String WRAPPED_SUCCESS_EXAMPLE = """
            {
              "statusCode": "SuccessCreated",
              "payload": {
                "registrationId": "8a5be5de-7c76-46ef-a1d5-4875d3f4a5dc"
              },
              "message": null
            }
            """;
    public static final String INTERNAL_LOOKUP_SUCCESS_EXAMPLE = """
            {
              "statusCode": "Success",
              "payload": {
                "registryIdentifier": "8a5be5de-7c76-46ef-a1d5-4875d3f4a5dc",
                "dppIdentifier": "e7d64b7b-18f2-4d77-9c41-2fa1d1d6b8aa",
                "productIdentifier": "04012345678902",
                "operatorIdentifier": "operator-123",
                "repoUrl": "http://localhost:8080",
                "registeredAt": "2026-05-19T00:00:00Z",
                "lastUpdatedAt": "2026-05-19T00:00:00Z"
              },
              "message": null
            }
            """;
    public static final String BAD_REQUEST_EXAMPLE = """
            {
              "statusCode": "ClientErrorBadRequest",
              "payload": null,
              "message": [
                {
                  "messageType": "Error",
                  "code": "MALFORMED_JSON",
                  "text": "Malformed JSON payload",
                  "correlationId": "demo-correlation-id",
                  "timestamp": "2026-07-13T10:00:00Z"
                }
              ]
            }
            """;
    public static final String METHOD_NOT_ALLOWED_EXAMPLE = """
            {
              "statusCode": "ClientMethodNotAllowed",
              "payload": null,
              "message": [{
                "messageType": "Error",
                "code": "METHOD_NOT_ALLOWED",
                "text": "HTTP method is not allowed for this registry endpoint",
                "correlationId": "demo-correlation-id",
                "timestamp": "2026-07-13T10:00:00Z"
              }]
            }
            """;
    public static final String REGISTRY_NOT_FOUND_EXAMPLE = """
            {
              "statusCode": "ClientErrorResourceNotFound",
              "payload": null,
              "message": [{
                "messageType": "Error",
                "code": "REGISTRY_NOT_FOUND",
                "text": "No registry record was found",
                "correlationId": "demo-correlation-id",
                "timestamp": "2026-07-13T10:00:00Z"
              }]
            }
            """;
    public static final String CONFLICT_EXAMPLE = """
            {
              "statusCode": "ClientResourceConflict",
              "payload": null,
              "message": [{
                "messageType": "Error",
                "code": "REGISTRY_CONFLICT",
                "text": "A registry record already exists for the DPP id",
                "correlationId": "demo-correlation-id",
                "timestamp": "2026-07-13T10:00:00Z"
              }]
            }
            """;
    public static final String INTERNAL_ERROR_EXAMPLE = """
            {
              "statusCode": "ServerInternalError",
              "payload": null,
              "message": [{
                "messageType": "Error",
                "code": "UNEXPECTED_ERROR",
                "text": "Unexpected registry error",
                "correlationId": "demo-correlation-id",
                "timestamp": "2026-07-13T10:00:00Z"
              }]
            }
            """;

    private RegistrySwaggerExamples() {
    }
}
