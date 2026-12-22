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
import dppsdk.core.validation.DppValidator;
import dppsdk.core.validation.ValidationException;
import dppsdk.core.validation.ValidationResult;
import dppsdk.core.validation.format.DataFormatValidator;
import dppsdk.auth.SemanticProfileContext;
import dppsdk.core.semantic.DataElementKind;
import dppsdk.core.semantic.SemanticDefinition;
import dppsdk.core.semantic.SemanticPath;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** Core semantic and format validation for any canonical passport. */
@Component
public final class CoreRepositoryProfile implements RepositoryProfile {
    public static final String SYNTHETIC_CONTENT_SPECIFICATION_ID = "urn:cir4fun:synthetic:core:1";
    private final DppValidator coreValidator = new DppValidator();
    private final DataFormatValidator formatValidator = new DataFormatValidator();
    private final SemanticProfileContext accessPolicyContext = new SemanticProfileContext(
            "core", "1.0.0", List.of(SYNTHETIC_CONTENT_SPECIFICATION_ID),
            (specifications, path) -> specifications.equals(List.of(SYNTHETIC_CONTENT_SPECIFICATION_ID))
                    && path.equals(SemanticPath.of("label"))
                    ? Optional.of(new SemanticDefinition(Optional.of(DataElementKind.SINGLE), Optional.of("label"),
                            Optional.of("urn:cir4fun:synthetic:core:field:label"), Optional.of("xsd:string")))
                    : Optional.empty());

    @Override
    public String id() {
        return "core";
    }

    @Override
    public SemanticProfileContext semanticProfileContext() {
        return accessPolicyContext;
    }

    @Override
    public void validateProfile(DigitalProductPassport passport) {
        ValidationResult core = coreValidator.validate(passport);
        ValidationResult formats = formatValidator.validate(passport);
        ValidationResult combined = ValidationResult.of(Stream.concat(core.issues().stream(),
                formats.issues().stream()).toList());
        if (!combined.isValid()) {
            throw new ValidationException("Core validation failed: " + combined.issues());
        }
    }
}
