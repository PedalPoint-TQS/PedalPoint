package tqs.ua.pedalpoint.backend.metrics;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;

/** The technical health of the service in the last hour (PDP-465). A value is null when there is no data yet. */
public record MetricsDto(
        @Schema(description = "95th percentile of the latency of the API responses, in milliseconds with 1 decimal; "
                + "null without responses", example = "42.5", nullable = true)
        BigDecimal apiLatencyP95Ms,
        @Schema(description = "5xx responses over all the API responses, 0 to 1 with 3 decimals; null without "
                + "responses", example = "0.002", nullable = true)
        BigDecimal errorRate,
        @Schema(description = "95th percentile of the delay between the emission of a telemetry reading and the "
                + "update of the e-bike, in seconds with 3 decimals; null without readings", example = "0.120",
                nullable = true)
        BigDecimal telemetryLagP95Seconds) {
}
