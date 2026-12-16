package demo.repo.repository.impl.memory;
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
