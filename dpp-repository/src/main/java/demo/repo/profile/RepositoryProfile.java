package demo.repo.profile;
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

import dppsdk.core.model.DigitalProductPassport;
import dppsdk.auth.SemanticProfileContext;

/** Startup-selected domain validation behavior over the canonical passport model. */
public interface RepositoryProfile {
    String id();
    void validateProfile(DigitalProductPassport passport);
    default SemanticProfileContext semanticProfileContext() {
        throw new IllegalStateException("Repository profile must provide an access-policy semantic context");
    }
}
