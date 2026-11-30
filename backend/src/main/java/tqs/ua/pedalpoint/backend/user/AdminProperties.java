package tqs.ua.pedalpoint.backend.user;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** First admin account, from PEDALPOINT_ADMIN_EMAIL and PEDALPOINT_ADMIN_PASSWORD. Both empty: no admin is created. */
@ConfigurationProperties("pedalpoint.admin")
public record AdminProperties(String email, String password) {
}
