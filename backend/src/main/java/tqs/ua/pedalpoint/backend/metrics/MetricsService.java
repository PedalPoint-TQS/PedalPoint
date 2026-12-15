package tqs.ua.pedalpoint.backend.metrics;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.OptionalDouble;

import org.springframework.stereotype.Service;

/** PDP-465: the technical metrics of the last hour, rounded for the backoffice. */
@Service
public class MetricsService {

    private final TechnicalMetrics metrics;

    public MetricsService(TechnicalMetrics metrics) {
        this.metrics = metrics;
    }

    public MetricsDto metrics() {
        return new MetricsDto(
                round(metrics.apiLatencyP95Millis(), 1),
                round(metrics.errorRate(), 3),
                round(metrics.telemetryLagP95Seconds(), 3));
    }

    private static BigDecimal round(OptionalDouble value, int decimals) {
        return value.isPresent()
                ? BigDecimal.valueOf(value.getAsDouble()).setScale(decimals, RoundingMode.HALF_UP)
                : null;
    }
}
