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

import dppsdk.core.model.DigitalProductPassport;
import dppsdk.auth.SemanticProfileContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Discovers profile adapters and resolves the configured profile once during startup. */
@Component
public final class RepositoryProfiles {
    private final RepositoryProfile core;
    private final RepositoryProfile selected;

    public RepositoryProfiles(@Value("${dpp.repo.profile:dpp4fun}") String configuredProfile,
                       Collection<RepositoryProfile> availableProfiles) {
        Map<String, RepositoryProfile> profiles = new TreeMap<>();
        for (RepositoryProfile profile : availableProfiles) {
            String id = profile.id().toLowerCase(Locale.ROOT);
            RepositoryProfile previous = profiles.putIfAbsent(id, profile);
            if (previous != null) {
                throw new IllegalStateException("Duplicate repository profile id '" + id + "'");
            }
        }
        core = profiles.get("core");
        if (core == null) {
            throw new IllegalStateException("The core repository profile adapter is required");
        }

        String profileId = configuredProfile == null || configuredProfile.isBlank()
                ? "dpp4fun" : configuredProfile.trim().toLowerCase(Locale.ROOT);
        selected = profiles.get(profileId);
        if (selected == null) {
            throw new IllegalArgumentException("Unknown dpp.repo.profile '" + configuredProfile
                    + "'. Available profiles: " + String.join(", ", profiles.keySet()));
        }
    }

    public RepositoryProfile selected() {
        return selected;
    }

    public SemanticProfileContext semanticProfileContext() { return selected.semanticProfileContext(); }

    public dppsdk.core.semantic.SemanticResolver semanticResolver() {
        return semanticProfileContext().resolver();
    }

    public void validate(DigitalProductPassport passport) {
        core.validateProfile(passport);
        if (selected != core) {
            selected.validateProfile(passport);
        }
    }
}
