package dpp.repository.security;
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

import java.io.InputStream;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.MediaType;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.http.HttpStatus;
import dppsdk.auth.AuthorizationPolicy;
import dppsdk.auth.AuthorizationPolicyLoader;
import dppsdk.auth.SemanticProfileContext;

@Configuration
class SecurityConfiguration {
    @Bean
    SecurityFilterChain repositorySecurity(HttpSecurity http,
            @Value("${dpp.repo.security.mode:secured}") String mode,
            @Value("${dpp.repo.security.swagger.enabled:false}") boolean swaggerEnabled,
            Environment environment) throws Exception {
        if (!SetOfModes.isValid(mode)) throw new IllegalStateException("dpp.repo.security.mode must be secured or demo-open");
        if ("demo-open".equals(mode) && !environment.acceptsProfiles(Profiles.of("demo-open")))
            throw new IllegalStateException("demo-open is available only with the explicit local demo-open profile");
        // CSRF abuses credentials the browser sends on its own (cookies). Requests without cookies, with a
        // bearer header, or in credential-free demo-open mode have nothing to forge and skip the token check;
        // anonymous calls then still get 401 from authentication instead of a CSRF rejection.
        http.csrf(csrf -> csrf.ignoringRequestMatchers(request -> "demo-open".equals(mode)
                || request.getHeader("Cookie") == null
                || String.valueOf(request.getHeader("Authorization")).regionMatches(true, 0, "Bearer ", 0, 7)));
        if ("demo-open".equals(mode)) {
            http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        } else {
            http.authorizeHttpRequests(auth -> {
                auth.requestMatchers(HttpMethod.GET, "/health", "/v1/dpps/*").permitAll();
                if (swaggerEnabled) auth.requestMatchers(HttpMethod.GET, "/").permitAll();
                auth.requestMatchers(swaggerEnabled ? new String[] {
                                "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**"}
                                : new String[0]).permitAll()
                        .requestMatchers(HttpMethod.POST, "/v1/dpps").authenticated()
                        .requestMatchers(HttpMethod.PATCH, "/v1/dpps/*").authenticated()
                        .requestMatchers(HttpMethod.DELETE, "/v1/dpps/*").authenticated()
                        .requestMatchers(HttpMethod.GET, "/v1/dpps/*/elements/*").authenticated()
                        .requestMatchers(HttpMethod.GET, "/v1/dppsByProductId/*").authenticated()
                        .requestMatchers(HttpMethod.GET, "/v1/dppsByIdAndDate/*").authenticated()
                        .requestMatchers(HttpMethod.POST, "/v1/dppsByProductIds").authenticated()
                        .requestMatchers(HttpMethod.GET, "/internal/dpps", "/internal/dpps/*/events").authenticated()
                        .requestMatchers(HttpMethod.PATCH, "/v1/dpps/*/elements/*").authenticated()
                        .anyRequest().denyAll();
            });
            AuthenticationEntryPoint entryPoint = unavailableRouteEntryPoint(swaggerEnabled);
            http.oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults())
                    .authenticationEntryPoint(entryPoint));
            http.exceptionHandling(exceptions -> exceptions
                    .authenticationEntryPoint(entryPoint)
                    .accessDeniedHandler(deniedRouteHandler(swaggerEnabled)));
        }
        return http.build();
    }

    @Bean
    @ConditionalOnProperty(name = "dpp.repo.security.mode", havingValue = "secured", matchIfMissing = true)
    JwtDecoder repositoryJwtDecoder(@Value("${dpp.repo.security.issuer}") String issuer,
            @Value("${dpp.repo.security.jwk-set-uri}") String jwkSetUri,
            @Value("${dpp.repo.security.audience}") String audience,
            @Value("${dpp.repo.security.token-purpose-claim:}") String purposeClaim,
            @Value("${dpp.repo.security.token-purpose-value:}") String purposeValue,
            @Value("${dpp.repo.security.jws-algorithms:RS256}") List<String> algorithms,
            @Value("${dpp.repo.security.local-demo:false}") boolean localDemo, Environment environment) {
        if (issuer.isBlank() || jwkSetUri.isBlank() || audience.isBlank())
            throw new IllegalStateException("issuer, jwk-set-uri and audience are required in secured mode");
        if (purposeClaim.isBlank() != purposeValue.isBlank())
            throw new IllegalStateException("Set both the access-token purpose claim and value, or neither");
        java.net.URI issuerUri = java.net.URI.create(issuer);
        java.net.URI jwkUri = java.net.URI.create(jwkSetUri);
        if (!issuerUri.isAbsolute() || issuerUri.getHost() == null || !jwkUri.isAbsolute() || jwkUri.getHost() == null
                || !List.of("https", "http").contains(issuerUri.getScheme())
                || !List.of("https", "http").contains(jwkUri.getScheme()))
            throw new IllegalStateException("Issuer and JWKS URI must be absolute HTTP(S) URLs");
        boolean httpsIssuer = "https".equals(issuerUri.getScheme());
        boolean httpsJwks = "https".equals(jwkUri.getScheme());
        if ((!httpsIssuer || !httpsJwks)
                && !(localDemo && environment.acceptsProfiles(Profiles.of("secure-demo"))))
            throw new IllegalStateException("Non-local secured mode needs HTTPS issuer and JWKS endpoints");
        if (localDemo && !(List.of("localhost", "127.0.0.1").contains(issuerUri.getHost())
                && List.of("keycloak", "localhost", "127.0.0.1").contains(jwkUri.getHost())))
            throw new IllegalStateException("Local-demo mode accepts only loopback issuer and local JWKS hosts");
        var builder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri);
        for (String name : algorithms) {
            SignatureAlgorithm algorithm = SignatureAlgorithm.from(name.trim());
            if (algorithm == null) throw new IllegalStateException("Unsupported JWS algorithm " + name);
            builder.jwsAlgorithm(algorithm);
        }
        NimbusJwtDecoder decoder = builder.build();
        decoder.setClaimSetConverter(org.springframework.security.oauth2.jwt.MappedJwtClaimSetConverter
                .withDefaults(java.util.Map.of("aud", claim -> claim)));
        OAuth2TokenValidator<Jwt> issuerAndTime = JwtValidators.createDefaultWithIssuer(issuer);
        OAuth2TokenValidator<Jwt> audienceValidator = jwt -> matchesAudience(jwt.getClaims().get("aud"), audience)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Invalid audience", null));
        OAuth2TokenValidator<Jwt> expirationRequired = jwt -> jwt.getExpiresAt() != null
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Expiration time is required", null));
        // Providers such as Keycloak mark access tokens with a claim (typ=Bearer); others need no purpose check.
        OAuth2TokenValidator<Jwt> accessPurpose = jwt -> purposeClaim.isBlank()
                || purposeValue.equals(jwt.getClaimAsString(purposeClaim))
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Token is not an access token", null));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(issuerAndTime, audienceValidator,
                expirationRequired, accessPurpose));
        return decoder;
    }

    static boolean matchesAudience(Object claim, String expected) {
        if (claim instanceof String audience) return expected.equals(audience);
        return claim instanceof java.util.Collection<?> audiences && audiences.contains(expected)
                && audiences.stream().allMatch(value -> value instanceof String text && !text.isBlank());
    }

    @Bean
    AuthorizationPolicy repositoryPolicy(@Value("${dpp.repo.security.mode:secured}") String mode,
            @Value("${dpp.repo.security.policy:classpath:security/demo-access-policy.json}") String location,
            @Value("${dpp.repo.security.local-demo:false}") boolean localDemo,
            ResourceLoader resources, Environment environment, SemanticProfileContext semanticProfile) {
        try {
            Resource resource = resources.getResource(location);
            try (InputStream stream = resource.getInputStream()) {
                AuthorizationPolicy policy = AuthorizationPolicyLoader.load(stream, semanticProfile);
                if ("secured".equals(mode) && "synthetic-local-demo".equals(policy.policyId())
                        && !(localDemo && environment.acceptsProfiles(Profiles.of("secure-demo"))))
                    throw new IllegalStateException("Synthetic policy requires the local secure-demo profile and local-demo trust");
                return policy;
            }
        } catch (Exception exception) {
            throw new IllegalStateException("Required access policy is missing or invalid", exception);
        }
    }

    @Bean
    @ConditionalOnProperty(name = "dpp.repo.security.mode", havingValue = "secured", matchIfMissing = true)
    TrustedPrincipalMapper trustedPrincipalMapper(@Value("${dpp.repo.security.issuer}") String issuer,
            @Value("${dpp.repo.security.claims.roles:roles}") String rolesClaim,
            @Value("${dpp.repo.security.claims.organization:organization}") String organizationClaim) {
        return new TrustedPrincipalMapper(issuer, rolesClaim, organizationClaim);
    }

    private static AccessDeniedHandler deniedRouteHandler(boolean swaggerEnabled) {
        return (request, response, exception) -> {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication instanceof AnonymousAuthenticationToken && isExposedRoute(request, swaggerEnabled)) {
                response.setStatus(HttpStatus.UNAUTHORIZED.value());
            } else {
                writeGenericNotFound(response);
            }
        };
    }

    private static AuthenticationEntryPoint unavailableRouteEntryPoint(boolean swaggerEnabled) {
        return (request, response, exception) -> {
            boolean available = isExposedRoute(request, swaggerEnabled);
            if (available) {
                response.setStatus(HttpStatus.UNAUTHORIZED.value());
            } else {
                writeGenericNotFound(response);
            }
        };
    }

    private static boolean isExposedRoute(HttpServletRequest request, boolean swaggerEnabled) {
        String requestUri = request.getRequestURI();
        String contextPath = request.getContextPath();
        String path = requestUri.startsWith(contextPath) ? requestUri.substring(contextPath.length()) : requestUri;
        if (!path.startsWith("/")) path = "/" + path;
        String method = request.getMethod();
        if ("GET".equals(method) && "/health".equals(path)) return true;
        if ("POST".equals(method) && "/v1/dpps".equals(path)) return true;
        if (("PATCH".equals(method) || "DELETE".equals(method))
                && path.matches("/v1/dpps/[^/]+")) return true;
        if ("GET".equals(method) && path.startsWith("/v1/dpps/")) {
            String id = path.substring("/v1/dpps/".length());
            if (!id.isEmpty() && !id.contains("/")) return true;
            int elementMarker = id.indexOf("/elements/");
            return elementMarker > 0 && elementMarker + "/elements/".length() < id.length()
                    && !id.substring(0, elementMarker).contains("/")
                    && !id.substring(elementMarker + "/elements/".length()).contains("/");
        }
        if ("GET".equals(method) && (path.startsWith("/v1/dppsByProductId/")
                || path.startsWith("/v1/dppsByIdAndDate/"))) return true;
        if ("POST".equals(method) && ("/v1/dppsByProductIds".equals(path))) return true;
        if ("GET".equals(method) && ("/internal/dpps".equals(path)
                || path.matches("/internal/dpps/[^/]+/events"))) return true;
        if ("PATCH".equals(method) && path.startsWith("/v1/dpps/")) {
            String remaining = path.substring("/v1/dpps/".length());
            int elementMarker = remaining.indexOf("/elements/");
            return elementMarker > 0 && elementMarker + "/elements/".length() < remaining.length()
                    && !remaining.substring(0, elementMarker).contains("/")
                    && !remaining.substring(elementMarker + "/elements/".length()).contains("/");
        }
        return swaggerEnabled && ("/swagger-ui.html".equals(path)
                || path.startsWith("/swagger-ui/") || path.startsWith("/v3/api-docs/"));
    }

    private static void writeGenericNotFound(HttpServletResponse response) throws java.io.IOException {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"statusCode\":\"ClientErrorResourceNotFound\",\"payload\":null}");
    }

    private static final class SetOfModes {
        private static boolean isValid(String value) { return "secured".equals(value) || "demo-open".equals(value); }
    }
}
