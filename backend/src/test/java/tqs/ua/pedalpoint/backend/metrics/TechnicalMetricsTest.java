package tqs.ua.pedalpoint.backend.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import io.micrometer.core.instrument.MockClock;
import io.micrometer.core.instrument.simple.SimpleConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** PDP-465: the meters keep the last hour only; the clock of the registry is moved to check it. */
class TechnicalMetricsTest {

    private MockClock clock;
    private TechnicalMetrics metrics;

    @BeforeEach
    void setUp() {
        clock = new MockClock();
        metrics = new TechnicalMetrics(new SimpleMeterRegistry(SimpleConfig.DEFAULT, clock));
    }

    @Requirement("PDP-465")
    @Test
    void withoutDataEveryValueIsAbsent() {
        assertThat(metrics.apiLatencyP95Millis()).isEmpty();
        assertThat(metrics.errorRate()).isEmpty();
        assertThat(metrics.telemetryLagP95Seconds()).isEmpty();
    }

    @Requirement("PDP-465")
    @Test
    void theLatencyP95IgnoresTheSlowestFivePercent() {
        for (int i = 0; i < 95; i++) {
            metrics.recordRequest(Duration.ofMillis(100), 200);
        }
        for (int i = 0; i < 5; i++) {
            metrics.recordRequest(Duration.ofSeconds(10), 200);
        }

        // 95 of 100 responses took 100 ms (the histogram is not exact, so a margin)
        assertThat(metrics.apiLatencyP95Millis().orElseThrow()).isBetween(90.0, 120.0);
    }

    @Requirement("PDP-465")
    @Test
    void theErrorRateIsTheShareOf5xxResponses() {
        metrics.recordRequest(Duration.ofMillis(10), 200);
        metrics.recordRequest(Duration.ofMillis(10), 404);
        metrics.recordRequest(Duration.ofMillis(10), 401);
        metrics.recordRequest(Duration.ofMillis(10), 500);

        assertThat(metrics.errorRate().orElseThrow()).isEqualTo(0.25);
    }

    @Requirement("PDP-465")
    @Test
    void only5xxResponsesCountAsErrors() {
        metrics.recordRequest(Duration.ofMillis(10), 499);
        metrics.recordRequest(Duration.ofMillis(10), 500);
        metrics.recordRequest(Duration.ofMillis(10), 503);
        metrics.recordRequest(Duration.ofMillis(10), 200);

        assertThat(metrics.errorRate().orElseThrow()).isEqualTo(0.5);
    }

    @Requirement("PDP-465")
    @Test
    void withoutErrorsTheRateIsZeroNotAbsent() {
        metrics.recordRequest(Duration.ofMillis(10), 200);

        assertThat(metrics.errorRate()).hasValue(0.0);
    }

    @Requirement("PDP-465")
    @Test
    void theTelemetryLagIsInSeconds() {
        for (int i = 0; i < 20; i++) {
            metrics.recordTelemetryLag(Duration.ofSeconds(2));
        }

        assertThat(metrics.telemetryLagP95Seconds().orElseThrow()).isBetween(1.8, 2.3);
    }

    @Requirement("PDP-465")
    @Test
    void aReadingFromTheFutureCountsAsNoDelay() {
        metrics.recordTelemetryLag(Duration.ofSeconds(-30));

        assertThat(metrics.telemetryLagP95Seconds().orElseThrow()).isLessThan(0.1);
    }

    @Requirement("PDP-465")
    @Test
    void measuresOlderThanAnHourAreForgotten() {
        metrics.recordRequest(Duration.ofMillis(10), 500);
        metrics.recordTelemetryLag(Duration.ofSeconds(2));
        assertThat(metrics.errorRate()).isPresent();

        clock.add(TechnicalMetrics.WINDOW.plusMinutes(1).toMillis(), TimeUnit.MILLISECONDS);

        assertThat(metrics.apiLatencyP95Millis()).isEmpty();
        assertThat(metrics.errorRate()).isEmpty();
        assertThat(metrics.telemetryLagP95Seconds()).isEmpty();
    }

    @Requirement("PDP-465")
    @Test
    void measuresOfThePastHourStillCount() {
        metrics.recordRequest(Duration.ofMillis(10), 500);

        clock.add(Duration.ofMinutes(30).toMillis(), TimeUnit.MILLISECONDS);
        metrics.recordRequest(Duration.ofMillis(10), 200);

        assertThat(metrics.errorRate().orElseThrow()).isEqualTo(0.5);
    }
}
