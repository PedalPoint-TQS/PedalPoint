package tqs.ua.pedalpoint.backend.demo;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/** Loads the demo data at startup when {@code pedalpoint.demo.enabled} is true (environment: PEDALPOINT_DEMO_ENABLED). */
@Component
@EnableConfigurationProperties(DemoProperties.class)
@ConditionalOnProperty(name = "pedalpoint.demo.enabled", havingValue = "true")
class DemoDataBootstrap implements ApplicationRunner {

    private final DemoDataService service;

    DemoDataBootstrap(DemoDataService service) {
        this.service = service;
    }

    @Override
    public void run(ApplicationArguments args) {
        service.seed();
    }
}
