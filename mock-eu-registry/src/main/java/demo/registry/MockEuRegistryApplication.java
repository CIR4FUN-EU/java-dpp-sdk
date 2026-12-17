package demo.registry;
import demo.registry.api.response.*;
import demo.registry.api.error.*;
import demo.registry.api.tracing.*;
import demo.registry.api.openapi.*;
import demo.registry.service.*;
import demo.registry.repository.*;
import demo.registry.repository.impl.memory.*;
import demo.registry.repository.impl.postgres.*;
import demo.registry.config.*;
import demo.registry.bootstrap.*;
import demo.registry.error.*;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class MockEuRegistryApplication {

    public static void main(String[] args) {
        SpringApplication.run(MockEuRegistryApplication.class, args);
    }
}
