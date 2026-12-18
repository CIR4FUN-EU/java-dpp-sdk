package dpp.repository.api.openapi;

import java.nio.charset.StandardCharsets;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.core.properties.SwaggerUiOAuthProperties;
import org.springdoc.core.providers.ObjectMapperProvider;
import org.springdoc.webmvc.ui.SwaggerIndexPageTransformer;
import org.springdoc.webmvc.ui.SwaggerIndexTransformer;
import org.springdoc.webmvc.ui.SwaggerWelcomeCommon;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.servlet.resource.TransformedResource;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "dpp.repo.security.mode", havingValue = "secured", matchIfMissing = true)
class SecureSwaggerUi {
    @Bean
    @ConditionalOnExpression("${dpp.repo.security.swagger.enabled:false} && ${springdoc.swagger-ui.enabled:true}")
    SwaggerIndexTransformer secureSwaggerIndex(SwaggerUiConfigProperties ui, SwaggerUiOAuthProperties oauth,
            SwaggerWelcomeCommon welcome, ObjectMapperProvider mapper,
            @Value("${dpp.repo.security.local-demo:false}") boolean localDemo,
            @Value("${dpp.repo.security.issuer:}") String issuer) {
        var springdoc = new SwaggerIndexPageTransformer(ui, oauth, welcome, mapper);
        return (request, resource, chain) -> {
            var transformed = springdoc.transform(request, resource, chain);
            if (!"swagger-initializer.js".equals(resource.getFilename())) return transformed;
            String initializer = transformed.getContentAsString(StandardCharsets.UTF_8);
            String plugins = """
                    function HideRequestCredentials() {
                      return { wrapComponents: { curl: () => () => null } };
                    }
                    """;
            if (localDemo) {
                if (!issuer.startsWith("http://localhost:") && !issuer.startsWith("http://127.0.0.1:"))
                    throw new IllegalStateException("Local Swagger sign-out requires a loopback Keycloak issuer");
                String logoutEndpoint = issuer + "/protocol/openid-connect/logout";
                plugins += ",\n" + """
                        function DemoKeycloakSignOut(system) {
                          return { wrapComponents: {
                            AuthorizeBtnContainer: (Original) => (props) => {
                              const React = system.React;
                              const signOut = () => {
                                const target = new URL("%s");
                                target.searchParams.set("client_id", "dpp-swagger-demo");
                                target.searchParams.set("post_logout_redirect_uri",
                                  window.location.origin + "/swagger-ui/index.html");
                                window.location.assign(target.toString());
                              };
                              return React.createElement("span", {
                                style: { display: "inline-flex", alignItems: "center", gap: "0.5rem" }
                              }, React.createElement(Original, props), React.createElement("button", {
                                className: "btn authorize", type: "button", onClick: signOut,
                                "aria-label": "Sign out of demo account"
                              }, "Sign out"));
                            }
                          }};
                        }
                        """.formatted(escapeJavaScriptString(logoutEndpoint));
            }
            var secureInitializer = initializer.replace("SwaggerUIBundle.plugins.DownloadUrl", plugins).replace("layout: \"StandaloneLayout\"", """
                    layout: "BaseLayout",
                    requestInterceptor: function (request) {
                      const headers = request.headers || {};
                      const authenticated = Object.keys(headers).some(key => key.toLowerCase() === "authorization");
                      if (authenticated && new URL(request.url, window.location.href).origin !== window.location.origin) {
                        throw new Error("Swagger only sends authorization to this Repository origin");
                      }
                      return request;
                    }
                    """);
            if (secureInitializer.equals(initializer) || !secureInitializer.contains("HideRequestCredentials")
                    || !secureInitializer.contains("requestInterceptor")) {
                throw new IllegalStateException("Unexpected Swagger initializer format");
            }
            if (localDemo && !secureInitializer.contains("DemoKeycloakSignOut"))
                throw new IllegalStateException("Could not install local-demo Keycloak sign-out control");
            if (localDemo) {
                // The demo realm only trusts the localhost redirect; Docker Desktop links open 127.0.0.1.
                secureInitializer = """
                        if (window.location.hostname === "127.0.0.1") {
                          window.location.replace(window.location.href.replace("//127.0.0.1", "//localhost"));
                        }
                        """ + secureInitializer;
            }
            return new TransformedResource(transformed, secureInitializer.getBytes(StandardCharsets.UTF_8));
        };
    }

    private static String escapeJavaScriptString(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
