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

import java.util.List;

/** Package-local implementation access for tests in neighboring repository packages. */
public final class RepositoryProfilesTestFactory {
    private RepositoryProfilesTestFactory() { }

    public static List<RepositoryProfile> defaultAdapters() {
        return List.of(new CoreRepositoryProfile(), new Dpp4FunRepositoryProfile());
    }

    public static RepositoryProfiles defaults() {
        return new RepositoryProfiles("dpp4fun", defaultAdapters());
    }
}
