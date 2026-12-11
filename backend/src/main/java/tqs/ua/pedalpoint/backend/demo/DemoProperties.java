package tqs.ua.pedalpoint.backend.demo;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Representative data for a shared environment (PDP-53). Off by default. {@code password} is the password of every
 * demo account; {@code loadUsers} is how many {@code load-NN@ua.pt} accounts the k6 load test (PDP-55) can use.
 */
@ConfigurationProperties("pedalpoint.demo")
public record DemoProperties(boolean enabled, String password, int loadUsers) {
}
