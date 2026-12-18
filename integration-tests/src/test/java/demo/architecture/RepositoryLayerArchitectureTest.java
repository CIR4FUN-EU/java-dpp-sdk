package demo.architecture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dpp.repository.DemoRepoApplication;
import dpp.repository.service.DppRepoService;
import java.util.Set;
import java.util.Arrays;
import java.lang.reflect.Modifier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@SpringBootTest(classes = DemoRepoApplication.class, properties = {
        "spring.main.web-application-type=servlet",
        "spring.profiles.active=demo-open",
        "dpp.repo.security.mode=demo-open",
        "debug=false",
        "logging.level.root=WARN",
        "logging.level.org.springframework=WARN"
})
class RepositoryLayerArchitectureTest {

    @Autowired
    private RequestMappingHandlerMapping mappings;

    @Test
    void hasFiveCapabilityControllersThatDoNotInjectRepositoryOperations() {
        Set<Class<?>> controllers = mappings.getHandlerMethods().values().stream()
                .map(handler -> handler.getBeanType())
                .filter(type -> type.isAnnotationPresent(RestController.class))
                .filter(type -> type.getPackageName().startsWith("dpp.repository."))
                .collect(Collectors.toSet());

        assertEquals(Set.of("DppLifecycleController", "DppLookupController", "DppElementController",
                        "InternalDppController", "RepositoryInfoController"),
                controllers.stream().map(Class::getSimpleName).collect(Collectors.toSet()));
        assertTrue(controllers.stream().allMatch(type -> type.getPackageName().equals("dpp.repository.api.controller")));
        for (Class<?> controller : controllers) {
            for (var constructor : controller.getDeclaredConstructors()) {
                assertTrue(Arrays.stream(constructor.getParameterTypes())
                        .noneMatch(RepositoryLayerArchitectureTest::isUnguardedDependency),
                        () -> controller.getSimpleName() + " injects an unguarded dependency");
            }
            for (Class<?> type = controller; type != Object.class; type = type.getSuperclass()) {
                for (var field : type.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers())) {
                        continue;
                    }
                    assertFalse(isUnguardedDependency(field.getType()),
                            () -> controller.getSimpleName() + " has an unguarded collaborator field: " + field);
                }
            }
        }
    }

    private static boolean isUnguardedDependency(Class<?> type) {
        String name = type.getPackageName();
        return name.startsWith("dpp.repository.repository")
                || (name.startsWith("dpp.repository.service") && type != DppRepoService.class);
    }

    @Test
    void springRegistersUniqueRepositoryRouteMappings() {
        var routes = mappings.getHandlerMethods().entrySet().stream()
                .filter(entry -> entry.getValue().getBeanType().getPackageName().equals("dpp.repository.api.controller"))
                .flatMap(entry -> entry.getKey().getMethodsCondition().getMethods().stream()
                        .flatMap(method -> entry.getKey().getPatternValues().stream()
                                .map(path -> method + " " + path)))
                .toList();
        var expected = Set.of("GET /", "GET /health",
                "POST /v1/dpps", "GET /v1/dpps/{dppId}", "PATCH /v1/dpps/{dppId}", "DELETE /v1/dpps/{dppId}",
                "GET /v1/dppsByProductId/{productId}", "GET /v1/dppsByIdAndDate/{dppId}", "POST /v1/dppsByProductIds",
                "GET /v1/dpps/{dppId}/elements/{elementIdPath}", "PATCH /v1/dpps/{dppId}/elements/{elementIdPath}",
                "GET /internal/dpps", "GET /internal/dpps/{dppId}/events");
        assertEquals(expected.size(), routes.size());
        assertEquals(expected, Set.copyOf(routes));
    }
}
