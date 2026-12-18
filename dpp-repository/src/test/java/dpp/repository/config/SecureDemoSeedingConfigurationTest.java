package dpp.repository.config;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dpp.repository.profile.RepositoryProfiles;
import dpp.repository.profile.RepositoryProfilesTestFactory;
import dpp.repository.repository.DppRepoBackend;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class SecureDemoSeedingConfigurationTest {

    @Test
    void doesNotSeedSyntheticPassportsWhenLocalDemoTrustIsDisabled() {
        DppRepoBackend backend = mock(DppRepoBackend.class);
        RepositoryProfiles profiles = new RepositoryProfiles("dpp4fun", RepositoryProfilesTestFactory.defaultAdapters());
        when(backend.existsAnyByDppId(anyString())).thenReturn(false);
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("secure-demo");
        environment.setProperty("dpp.repo.security.local-demo", "false");

        new RepoConfiguration().seedDefaultPostmanDpp(backend, profiles, "secured", environment)
                .afterSingletonsInstantiated();

        verifyNoInteractions(backend);
    }

    @Test
    void seedsSyntheticPassportsWhenSecureLocalDemoIsExplicitlyEnabled() {
        DppRepoBackend backend = mock(DppRepoBackend.class);
        RepositoryProfiles profiles = new RepositoryProfiles("dpp4fun", RepositoryProfilesTestFactory.defaultAdapters());
        when(backend.existsAnyByDppId(anyString())).thenReturn(false);
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("secure-demo");
        environment.setProperty("dpp.repo.security.local-demo", "true");

        new RepoConfiguration().seedDefaultPostmanDpp(backend, profiles, "secured", environment)
                .afterSingletonsInstantiated();

        verify(backend, times(8)).create(any(), any());
    }
}
