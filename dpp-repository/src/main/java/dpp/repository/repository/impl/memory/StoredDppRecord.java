package dpp.repository.repository.impl.memory;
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

import java.time.Instant;

public record StoredDppRecord(
        String dppId,
        String productId,
        String economicOperatorId,
        String dppJson,
        Instant createdAt,
        Instant updatedAt,
        Instant deletedAt,
        boolean deleted
) {

    StoredDppRecord withUpdatedJson(String operator, String updatedJson, Instant updatedAt) {
        return new StoredDppRecord(dppId, productId, operator, updatedJson, createdAt, updatedAt, deletedAt, deleted);
    }

    StoredDppRecord withDeleted(Instant deletedAt) {
        return new StoredDppRecord(dppId, productId, economicOperatorId, dppJson, createdAt, deletedAt, deletedAt, true);
    }
}
