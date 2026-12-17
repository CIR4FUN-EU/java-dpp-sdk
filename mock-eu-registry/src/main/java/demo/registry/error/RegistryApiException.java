package demo.registry.error;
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

import dpp.registry.payloads.DppStatusCode;

public class RegistryApiException extends RuntimeException {

    private final DppStatusCode statusCode;
    private final String errorCode;

    public RegistryApiException(DppStatusCode statusCode, String errorCode, String message) {
        super(message);
        this.statusCode = statusCode;
        this.errorCode = errorCode;
    }

    public DppStatusCode statusCode() {
        return statusCode;
    }

    public String errorCode() {
        return errorCode;
    }
}
