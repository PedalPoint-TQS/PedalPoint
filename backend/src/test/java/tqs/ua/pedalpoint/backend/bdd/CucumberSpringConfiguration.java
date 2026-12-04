package tqs.ua.pedalpoint.backend.bdd;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import io.cucumber.spring.CucumberContextConfiguration;
import tqs.ua.pedalpoint.backend.MosquittoContainer;
import tqs.ua.pedalpoint.backend.TestcontainersConfiguration;

/**
 * One Spring context (full app + PostgreSQL and Mosquitto in containers) shared by all Cucumber scenarios.
 * The booking scheduler is off: the scenarios set the time and BookingSteps processes the due bookings after each step.
 */
@CucumberContextConfiguration
@SpringBootTest(properties = "pedalpoint.bookings.scheduler.enabled=false")
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, CucumberSpringConfiguration.ClockConfiguration.class })
public class CucumberSpringConfiguration {

    @DynamicPropertySource
    static void mosquitto(DynamicPropertyRegistry registry) {
        MosquittoContainer.register(registry);
    }

    /** Replaces the system clock, so the scenarios can set the time ("the time is ..."). */
    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {

        @Bean
        @Primary
        ScenarioClock scenarioClock() {
            return new ScenarioClock();
        }
    }
}
