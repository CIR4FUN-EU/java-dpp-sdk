package dpp.repository.error;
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

import dpp.repo.payloads.DppStatusCode;

public class RepoApiException extends RuntimeException {

    private final DppStatusCode statusCode;
    private final String errorCode;

    public RepoApiException(DppStatusCode statusCode, String errorCode, String message) {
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
