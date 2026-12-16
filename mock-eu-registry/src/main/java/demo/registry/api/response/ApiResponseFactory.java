package demo.registry.api.response;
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

import dpp.registry.payloads.DppApiMessage;
import dpp.registry.payloads.DppApiResponse;
import dpp.registry.payloads.DppStatusCode;
import dpp.registry.payloads.MessageType;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/**
 * Builds the standard API wrapper used by the mock registry service.
 *
 * <p>The registry and repository mocks intentionally share the same envelope shape so the client can
 * parse both services uniformly.</p>
 */
@Component
public class ApiResponseFactory {

    public <T> ResponseEntity<DppApiResponse<T>> success(HttpStatus httpStatus, DppStatusCode statusCode, T payload) {
        DppApiResponse<T> response = new DppApiResponse<>();
        response.setStatusCode(statusCode);
        response.setPayload(payload);
        return ResponseEntity.status(httpStatus).body(response);
    }

    public ResponseEntity<DppApiResponse<Void>> error(HttpStatus httpStatus, DppStatusCode statusCode, String code, String message) {
        if (httpStatus == HttpStatus.NOT_IMPLEMENTED) {
            return ResponseEntity.status(httpStatus).build();
        }
        // Error responses include correlation IDs for traceability across client logs and server logs.
        DppApiMessage apiMessage = new DppApiMessage(MessageType.Error, message);
        apiMessage.setCode(code);
        apiMessage.setCorrelationId(CorrelationIdHolder.get());
        apiMessage.setTimestamp(Instant.now());

        DppApiResponse<Void> response = new DppApiResponse<>();
        response.setStatusCode(statusCode);
        response.setMessage(List.of(apiMessage));
        return ResponseEntity.status(httpStatus).body(response);
    }
}
