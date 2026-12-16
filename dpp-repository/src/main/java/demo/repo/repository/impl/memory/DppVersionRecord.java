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

public record DppVersionRecord(
        String versionId,
        String dppId,
        String productId,
        String dppJson,
        Instant validFrom,
        Instant createdAt
) {
}
