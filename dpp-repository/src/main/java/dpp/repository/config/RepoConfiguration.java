package dpp.repository.config;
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

import dpp.repository.profile.RepositoryProfiles;
import dpp.repository.profile.RepositoryProfile;

import dppsdk.dpp4fun.model.Dpp4Fun;
import dppsdk.core.transport.json.DppJsonCodec;
import dppsdk.postgres.core.PostgresDppRepository;
import dppsdk.postgres.events.PostgresDppRepositoryWithEvents;
import dppsdk.postgres.dpp4fun.Dpp4FunPostgresRepository;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;

/**
 * Wiring for the demo repository backend.
 *
 * <p>Memory remains the default backend. PostgreSQL is opt-in through {@code dpp.repo.backend=postgres}.</p>
 */
@Configuration
public class RepoConfiguration {

    @Bean
    dppsdk.auth.SemanticProfileContext repositorySemanticProfile(RepositoryProfiles profiles) {
        return profiles.semanticProfileContext();
    }

    @Bean
    Clock systemClock() {
        return Clock.systemUTC();
    }

    @Bean
    DppJsonCodec dppJsonCodec() {
        return new DppJsonCodec();
    }

    @Bean
    @ConditionalOnProperty(name = "dpp.repo.backend", havingValue = "memory", matchIfMissing = true)
    DppRepoBackend inMemoryRepoBackend(InMemoryDppStore store, DppJsonCodec dppJsonCodec,
                                       @Value("${dpp.repo.events.enabled:true}") boolean eventsEnabled) {
        return new InMemoryDppRepoBackend(store, dppJsonCodec, eventsEnabled);
    }

    @Bean
    @ConditionalOnProperty(name = "dpp.repo.backend", havingValue = "postgres")
    DataSource postgresDataSource(
            @org.springframework.beans.factory.annotation.Value("${spring.datasource.url}") String url,
            @org.springframework.beans.factory.annotation.Value("${spring.datasource.username}") String username,
            @org.springframework.beans.factory.annotation.Value("${spring.datasource.password}") String password
    ) {
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setURL(url);
        dataSource.setUser(username);
        dataSource.setPassword(password);
        return dataSource;
    }

    @Bean
    @ConditionalOnProperty(name = "dpp.repo.backend", havingValue = "postgres")
    PostgresDppRepository postgresDppRepository(DataSource dataSource, RepositoryProfiles profiles) {
        PostgresDppRepository repository = new PostgresDppRepository(dataSource);
        repository.initializeRepositoryProfile(profiles.selected().id());
        return repository;
    }

    @Bean
    @ConditionalOnProperty(name = "dpp.repo.backend", havingValue = "postgres")
    DppRepoBackend postgresRepoBackend(DataSource dataSource, PostgresDppRepository repository,
            RepositoryProfiles profiles,
            @Value("${dpp.repo.events.enabled:true}") boolean eventsEnabled) {
        RepositoryProfile profile = profiles.selected();
        if (profile.id().equals("dpp4fun")) {
            Dpp4FunPostgresRepository dpp4FunRepository = new Dpp4FunPostgresRepository(dataSource, eventsEnabled);
            // This opt-in demo backend explicitly bootstraps its required schemas before seed operations.
            dpp4FunRepository.initializeSchema();
            return new PostgresDppRepoBackend(dpp4FunRepository);
        }
        PostgresDppRepositoryWithEvents events = null;
        if (eventsEnabled) {
            events = new PostgresDppRepositoryWithEvents(dataSource);
            events.initializeSchema();
        }
        return new CorePostgresDppRepoBackend(repository, events);
    }

    @Bean
    SmartInitializingSingleton seedDefaultPostmanDpp(DppRepoBackend repositoryBackend, RepositoryProfiles profiles,
                                             @Value("${dpp.repo.security.mode:secured}") String securityMode,
                                             org.springframework.core.env.Environment environment) {
        return () -> {
            if ("secured".equals(securityMode)
                    && (!environment.acceptsProfiles(org.springframework.core.env.Profiles.of("secure-demo"))
                            || !environment.getProperty("dpp.repo.security.local-demo", Boolean.class, false))) return;
            if (profiles.selected().id().equals("core")) {
                seedCoreSwaggerDpp(repositoryBackend, profiles, PostmanSeedData.DPP_ID, PostmanSeedData.PRODUCT_ID);
                seedCoreSwaggerDpp(repositoryBackend, profiles, PostmanSeedData.HISTORICAL_SWAGGER_DPP_ID,
                        PostmanSeedData.HISTORICAL_SWAGGER_PRODUCT_ID);
                return;
            }
            seedIfMissing(repositoryBackend, profiles, PostmanSeedData.DPP_ID, PostmanSeedData.createSeedDpp());
            seedIfMissing(repositoryBackend, profiles, PostmanSeedData.DELETE_EXAMPLE_DPP_ID, PostmanSeedData.createDeleteExampleDpp());
            seedIfMissing(repositoryBackend, profiles, PostmanSeedData.LIFECYCLE_DEFAULT_DPP_ID, PostmanSeedData.createLifecycleDefaultDpp());
            seedIfMissing(repositoryBackend, profiles, PostmanSeedData.LIFECYCLE_DELETE_DPP_ID, PostmanSeedData.createLifecycleDeleteDpp());
            seedIfMissing(repositoryBackend, profiles, PostmanSeedData.FINE_GRAINED_DEFAULT_DPP_ID, PostmanSeedData.createFineGrainedDefaultDpp());
            seedIfMissing(repositoryBackend, profiles, PostmanSeedData.FINE_GRAINED_DELETE_DPP_ID, PostmanSeedData.createFineGrainedDeleteDpp());
            seedIfMissing(repositoryBackend, profiles, PostmanSeedData.REGISTRY_DELETE_DPP_ID, PostmanSeedData.createRegistryDeleteDpp());
            seedHistoricalSwaggerDppIfMissing(repositoryBackend, profiles);
        };
    }

    private static void seedCoreSwaggerDpp(DppRepoBackend backend, RepositoryProfiles profiles,
                                            String dppId, String productId) {
        if (!backend.existsAnyByDppId(dppId)) {
            var passport = PostmanSeedData.createSwaggerDpp("core", dppId, productId);
            profiles.validate(passport);
            backend.create(passport, PostmanSeedData.HISTORICAL_SWAGGER_VALID_FROM);
        }
    }

    private static void seedIfMissing(DppRepoBackend repositoryBackend, RepositoryProfiles profiles, String dppId,
                                      dppsdk.dpp4fun.model.Dpp4Fun dpp) {
        if (!repositoryBackend.existsAnyByDppId(dppId)) {
            var passport = dpp.asDigitalProductPassport();
            profiles.validate(passport);
            repositoryBackend.create(passport, java.time.Instant.now());
        }
    }

    private static void seedHistoricalSwaggerDppIfMissing(DppRepoBackend repositoryBackend,
                                                           RepositoryProfiles profiles) {
        if (!repositoryBackend.existsAnyByDppId(PostmanSeedData.HISTORICAL_SWAGGER_DPP_ID)) {
            var passport = PostmanSeedData.createHistoricalSwaggerDpp().asDigitalProductPassport();
            profiles.validate(passport);
            repositoryBackend.create(passport, PostmanSeedData.HISTORICAL_SWAGGER_VALID_FROM);
        }
    }

}
