package tqs.ua.pedalpoint.backend.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.OptionalDouble;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.Test;

class MetricsServiceTest {

    private final TechnicalMetrics technical = mock(TechnicalMetrics.class);
    private final MetricsService service = new MetricsService(technical);

    @Requirement("PDP-465")
    @Test
    void withoutDataEveryValueIsNull() {
        when(technical.apiLatencyP95Millis()).thenReturn(OptionalDouble.empty());
        when(technical.errorRate()).thenReturn(OptionalDouble.empty());
        when(technical.telemetryLagP95Seconds()).thenReturn(OptionalDouble.empty());

        MetricsDto dto = service.metrics();

        assertThat(dto.apiLatencyP95Ms()).isNull();
        assertThat(dto.errorRate()).isNull();
        assertThat(dto.telemetryLagP95Seconds()).isNull();
    }

    @Requirement("PDP-465")
    @Test
    void roundsHalfUpToTheDecimalsOfTheContract() {
        when(technical.apiLatencyP95Millis()).thenReturn(OptionalDouble.of(42.25));
        when(technical.errorRate()).thenReturn(OptionalDouble.of(0.0025));
        when(technical.telemetryLagP95Seconds()).thenReturn(OptionalDouble.of(0.1205));

        MetricsDto dto = service.metrics();

        assertThat(dto.apiLatencyP95Ms()).isEqualByComparingTo(new BigDecimal("42.3"));
        assertThat(dto.errorRate()).isEqualByComparingTo(new BigDecimal("0.003"));
        assertThat(dto.telemetryLagP95Seconds()).isEqualByComparingTo(new BigDecimal("0.121"));
        assertThat(dto.errorRate().scale()).isEqualTo(3);
    }

    @Requirement("PDP-465")
    @Test
    void aZeroErrorRateIsKeptWithItsDecimals() {
        when(technical.apiLatencyP95Millis()).thenReturn(OptionalDouble.of(10));
        when(technical.errorRate()).thenReturn(OptionalDouble.of(0));
        when(technical.telemetryLagP95Seconds()).thenReturn(OptionalDouble.empty());

        assertThat(service.metrics().errorRate()).hasToString("0.000");
    }
}
