package demo.repo.profile;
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
