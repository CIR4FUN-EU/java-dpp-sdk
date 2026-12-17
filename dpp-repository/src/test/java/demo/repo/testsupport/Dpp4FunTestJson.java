package demo.repo.testsupport;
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

import dppsdk.dpp4fun.model.Dpp4Fun;
import dppsdk.dpp4fun.transport.Dpp4FunJsonCodec;

/** JSON encoding for Dpp4Fun values used as controller test request bodies. */
public final class Dpp4FunTestJson {
    private static final Dpp4FunJsonCodec CODEC = new Dpp4FunJsonCodec();

    private Dpp4FunTestJson() {
    }

    public static String encode(Dpp4Fun dpp) {
        return CODEC.toJson(dpp);
    }
}
