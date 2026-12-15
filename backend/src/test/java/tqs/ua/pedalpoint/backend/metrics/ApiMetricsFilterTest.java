package tqs.ua.pedalpoint.backend.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ApiMetricsFilterTest {

    private final TechnicalMetrics metrics = new TechnicalMetrics(new SimpleMeterRegistry());
    private final ApiMetricsFilter filter = new ApiMetricsFilter(metrics);

    private MockHttpServletResponse call(String uri, int status) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", uri), response, new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest request, jakarta.servlet.ServletResponse resp) {
                ((MockHttpServletResponse) resp).setStatus(status);
            }
        });
        return response;
    }

    @Requirement("PDP-465")
    @Test
    void measuresTheResponsesOfTheApi() throws Exception {
        call("/api/hubs", 200);
        call("/api/me/trips", 500);

        assertThat(metrics.apiLatencyP95Millis()).isPresent();
        assertThat(metrics.errorRate().orElseThrow()).isEqualTo(0.5);
    }

    @Requirement("PDP-465")
    @Test
    void doesNotMeasureWhatIsNotTheApi() throws Exception {
        call("/actuator/health", 200);
        call("/swagger-ui/index.html", 200);

        assertThat(metrics.apiLatencyP95Millis()).isEmpty();
    }

    @Requirement("PDP-465")
    @Test
    void anExceptionCountsAsAnErrorAndIsNotSwallowed() {
        assertThatThrownBy(() -> filter.doFilter(new MockHttpServletRequest("GET", "/api/hubs"),
                new MockHttpServletResponse(), (request, response) -> {
                    throw new IllegalStateException("boom");
                })).isInstanceOf(IllegalStateException.class);

        assertThat(metrics.errorRate().orElseThrow()).isEqualTo(1.0);
    }
}
