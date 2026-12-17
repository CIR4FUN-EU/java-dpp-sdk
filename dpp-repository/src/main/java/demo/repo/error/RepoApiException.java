package demo.repo.error;
import demo.repo.api.response.*;
import demo.repo.api.error.*;
import demo.repo.api.tracing.*;
import demo.repo.api.openapi.*;
import demo.repo.service.*;
import demo.repo.repository.*;
import demo.repo.repository.impl.memory.*;
import demo.repo.repository.impl.postgres.*;
import demo.repo.profile.*;
import demo.repo.security.*;
import demo.repo.config.*;
import demo.repo.bootstrap.*;
import demo.repo.error.*;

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
