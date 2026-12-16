package demo.registry.bootstrap;
import demo.registry.api.response.*;
import demo.registry.api.error.*;
import demo.registry.api.tracing.*;
import demo.registry.api.openapi.*;
import demo.registry.service.*;
import demo.registry.repository.*;
import demo.registry.repository.impl.memory.*;
import demo.registry.repository.impl.postgres.*;
import demo.registry.config.*;
import demo.registry.bootstrap.*;
import demo.registry.error.*;

import java.time.Instant;

public final class PostmanSeedData {

    public static final String REGISTRY_ID = "8a5be5de-7c76-46ef-a1d5-4875d3f4a5dc";
    public static final String DPP_ID = "e7d64b7b-18f2-4d77-9c41-2fa1d1d6b8aa";
    public static final String PRODUCT_ID = "04012345678902";
    public static final String OPERATOR_ID = "operator-123";
    public static final Instant REGISTERED_AT = Instant.parse("2026-05-19T00:00:00Z");

    private PostmanSeedData() {
    }
}
