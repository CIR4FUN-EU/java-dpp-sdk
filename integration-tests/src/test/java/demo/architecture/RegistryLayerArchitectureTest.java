package demo.architecture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import demo.registry.MockEuRegistryApplication;
import demo.registry.api.response.ApiResponseFactory;
import demo.registry.repository.RegistryBackend;
import demo.registry.service.DppRegistryService;
import java.util.Set;
import java.lang.reflect.Modifier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@SpringBootTest(classes = MockEuRegistryApplication.class, properties = {
        "spring.main.web-application-type=servlet",
        "debug=false",
        "logging.level.root=WARN",
        "logging.level.org.springframework=WARN"
})
class RegistryLayerArchitectureTest {

    @Autowired
    private RequestMappingHandlerMapping mappings;

    @Test
    void hasRegistrationLookupAndInfoControllersThatUseTheServiceFacade() {
        Set<Class<?>> controllers = mappings.getHandlerMethods().values().stream()
                .map(handler -> handler.getBeanType())
                .filter(type -> type.isAnnotationPresent(RestController.class))
                .filter(type -> type.getPackageName().startsWith("demo.registry."))
                .collect(Collectors.toSet());

        assertEquals(Set.of("DppRegistrationController", "DppRegistryLookupController", "RegistryInfoController"),
                controllers.stream().map(Class::getSimpleName).collect(Collectors.toSet()));
        assertTrue(controllers.stream().allMatch(type -> type.getPackageName().equals("demo.registry.api.controller")));
        for (Class<?> controller : controllers) {
            assertEquals(Set.of(DppRegistryService.class, ApiResponseFactory.class),
                    Set.of(controller.getDeclaredConstructors()[0].getParameterTypes()),
                    () -> controller.getSimpleName() + " must receive only the guarded service and response factory");
            for (Class<?> type = controller; type != Object.class; type = type.getSuperclass()) {
                for (var field : type.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers())) {
                        continue;
                    }
                    assertTrue(DppRegistryService.class.isAssignableFrom(field.getType())
                            || ApiResponseFactory.class.isAssignableFrom(field.getType()));
                    assertFalse(RegistryBackend.class.isAssignableFrom(field.getType()));
                }
            }
        }
    }

    @Test
    void springRegistersUniqueRegistryRouteMappings() {
        var routeMappings = mappings.getHandlerMethods().keySet();
        assertEquals(routeMappings.size(), Set.copyOf(routeMappings).size());
        assertTrue(routeMappings.size() >= 6);
    }
}
