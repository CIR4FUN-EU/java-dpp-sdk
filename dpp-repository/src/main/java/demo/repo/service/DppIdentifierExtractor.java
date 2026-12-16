package demo.repo.service;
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
import dppsdk.core.model.DigitalProductPassport;
import org.springframework.stereotype.Component;

/**
 * Centralizes how the demo repository extracts identifiers from SDK DPP objects.
 *
 * <p>Keeping identifier access here avoids duplicating field assumptions across create/update paths and
 * makes missing-ID failures consistent.</p>
 */
@Component
public class DppIdentifierExtractor {

    String extractDppId(DigitalProductPassport dpp) {
        String dppId = dpp.getDppHeader().getDigitalProductPassportId();
        if (dppId == null || dppId.isBlank()) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "MISSING_DPP_ID",
                    "The DPP does not expose a usable dpp identifier");
        }
        return dppId;
    }

    String extractProductId(DigitalProductPassport dpp) {
        String productId = dpp.getDppHeader().getUniqueProductIdentifier();
        if (productId == null || productId.isBlank()) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest, "MISSING_PRODUCT_ID",
                    "The DPP does not expose a usable product identifier");
        }
        return productId;
    }
}
