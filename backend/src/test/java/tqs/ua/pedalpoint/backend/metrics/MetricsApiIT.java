package tqs.ua.pedalpoint.backend.metrics;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.web.servlet.MockMvc;

import tqs.ua.pedalpoint.backend.TestcontainersConfiguration;
import tqs.ua.pedalpoint.backend.security.JwtTokenService;
import tqs.ua.pedalpoint.backend.user.AppUser;
import tqs.ua.pedalpoint.backend.user.Role;
import tqs.ua.pedalpoint.backend.user.UserProfile;

/**
 * Integration test (PDP-465): full app, so the security of /api/client/metrics, the filter that measures the
 * responses and the JSON are checked together. Other tests of the same context also send requests, so the values
 * are only checked for their presence and their range; the calculations are in TechnicalMetricsTest.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class MetricsApiIT {

    private static final String METRICS = "/api/client/metrics";

    private final MockMvc mvc;
    private final JwtTokenService tokens;

    MetricsApiIT(MockMvc mvc, JwtTokenService tokens) {
        this.mvc = mvc;
        this.tokens = tokens;
    }

    @Requirement("PDP-465")
    @Test
    void theMetricsNeedAToken() throws Exception {
        mvc.perform(get(METRICS)).andExpect(status().isUnauthorized());
    }

    @Requirement("PDP-465")
    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "USER", "OPERATOR", "TECHNICIAN" })
    void otherRolesAreForbidden(Role role) throws Exception {
        mvc.perform(get(METRICS).header(HttpHeaders.AUTHORIZATION, token(role)))
                .andExpect(status().isForbidden());
    }

    @Requirement("PDP-465")
    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "CLIENT_MANAGER", "ADMIN" })
    void theUniversityManagerAndTheAdminCanReadTheMetrics(Role role) throws Exception {
        mvc.perform(get(METRICS).header(HttpHeaders.AUTHORIZATION, token(role)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasKey("apiLatencyP95Ms")))
                .andExpect(jsonPath("$", hasKey("errorRate")))
                .andExpect(jsonPath("$", hasKey("telemetryLagP95Seconds")));
    }

    @Requirement("PDP-465")
    @Test
    void theResponsesOfTheApiAreMeasured() throws Exception {
        // the rejected request above and this one are API responses; a 4xx is not an error of the server
        mvc.perform(get("/api/hubs")).andExpect(status().isOk());
        mvc.perform(get(METRICS)).andExpect(status().isUnauthorized());

        mvc.perform(get(METRICS).header(HttpHeaders.AUTHORIZATION, token(Role.CLIENT_MANAGER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.apiLatencyP95Ms").value(notNullValue()))
                .andExpect(jsonPath("$.apiLatencyP95Ms").isNumber())
                .andExpect(jsonPath("$.errorRate").isNumber())
                .andExpect(jsonPath("$.errorRate").value(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.greaterThanOrEqualTo(0.0), org.hamcrest.Matchers.lessThan(1.0))))
                // the decimals of the contract are kept in the JSON
                .andExpect(content().string(containsString("\"errorRate\":0.")));
    }

    private String token(Role role) {
        AppUser user = new AppUser("metrics-" + role.name().toLowerCase() + "@ua.pt", "unused", role, UserProfile.STAFF);
        return "Bearer " + tokens.issueToken(user).accessToken();
    }
}
