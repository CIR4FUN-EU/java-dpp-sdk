package dpp.repository.profile;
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
