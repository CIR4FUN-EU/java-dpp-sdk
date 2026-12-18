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
import dppsdk.core.validation.ValidationException;
import dppsdk.dpp4fun.model.Dpp4Fun;
import dppsdk.dpp4fun.semantic.Dpp4FunSemanticResolver;
import dppsdk.auth.SemanticProfileContext;
import dppsdk.dpp4fun.validation.Dpp4FunValidationService;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;

/** Dpp4Fun facade validation, which already composes the SDK core validation layer. */
@Component
public final class Dpp4FunRepositoryProfile implements RepositoryProfile {
    private final Dpp4FunValidationService validator = new Dpp4FunValidationService();
    private final dppsdk.dpp4fun.semantic.Dpp4FunSemanticProfile semanticProfile =
            dppsdk.dpp4fun.semantic.Dpp4FunSemanticProfile.loadDefault();
    private final Dpp4FunSemanticResolver resolver = new Dpp4FunSemanticResolver(semanticProfile);
    private final SemanticProfileContext accessPolicyContext = createAuthorizationPolicyContext();

    @Override
    public String id() {
        return "dpp4fun";
    }

    @Override
    public SemanticProfileContext semanticProfileContext() { return accessPolicyContext; }

    private SemanticProfileContext createAuthorizationPolicyContext() {
        var supportedSpecifications = new LinkedHashSet<>(semanticProfile.contentSpecificationIds());
        supportedSpecifications.addAll(semanticProfile.variantContentSpecificationIds().values());
        return new SemanticProfileContext("dpp4fun", semanticProfile.profileVersion(),
                List.copyOf(supportedSpecifications), resolver);
    }

    @Override
    public void validateProfile(DigitalProductPassport passport) {
        try {
            var result = validator.validateProfile(Dpp4Fun.from(passport));
            if (!result.isValid()) {
                throw new ValidationException("Dpp4Fun validation failed: " + result.issues());
            }
        } catch (IllegalArgumentException exception) {
            throw new ValidationException("Dpp4Fun profile validation failed: " + exception.getMessage(), exception);
        }
    }
}
