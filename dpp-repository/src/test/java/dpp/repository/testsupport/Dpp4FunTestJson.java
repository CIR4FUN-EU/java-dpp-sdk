package dpp.repository.testsupport;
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
