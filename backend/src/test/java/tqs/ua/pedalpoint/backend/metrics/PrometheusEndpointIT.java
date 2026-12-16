package tqs.ua.pedalpoint.backend.metrics;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.web.servlet.MockMvc;

import tqs.ua.pedalpoint.backend.TestcontainersConfiguration;

/**
 * Integration test (PDP-464): the Prometheus endpoint is read without a token (Prometheus has none) and exposes what
 * the Grafana dashboard queries. Tests switch metrics export off, so it is switched on here.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "management.prometheus.metrics.export.enabled=true")
@AutoConfigureMockMvc
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class PrometheusEndpointIT {

    private static final String PROMETHEUS = "/actuator/prometheus";

    private final MockMvc mvc;

    PrometheusEndpointIT(MockMvc mvc) {
        this.mvc = mvc;
    }

    @Requirement("PDP-464")
    @Test
    void prometheusReadsTheMetricsWithoutAToken() throws Exception {
        mvc.perform(get("/api/hubs")).andExpect(status().isOk());

        mvc.perform(get(PROMETHEUS))
                .andExpect(status().isOk())
                // the latency and the error counters of the API, with buckets for histogram_quantile
                .andExpect(content().string(containsString("pedalpoint_api_latency_seconds_bucket")))
                .andExpect(content().string(containsString("pedalpoint_api_latency_seconds_count")))
                // the telemetry delay is registered even before a reading arrives
                .andExpect(content().string(containsString("pedalpoint_telemetry_lag_seconds")))
                // the standard metric of the HTTP requests, with the buckets of the SLOs (0.3 s and 0.8 s)
                .andExpect(content().string(containsString("http_server_requests_seconds_bucket")))
                .andExpect(content().string(containsString("le=\"0.3\"")))
                .andExpect(content().string(containsString("le=\"0.8\"")));
    }
}
