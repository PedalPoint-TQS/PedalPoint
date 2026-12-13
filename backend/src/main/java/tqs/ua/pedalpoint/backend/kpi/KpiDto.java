package tqs.ua.pedalpoint.backend.kpi;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** The business KPIs of a period (US-33). A rate or the mean time to repair is null when the period has no data for it. */
public record KpiDto(
        @Schema(description = "Time IN_USE over the time in service (not RETIRED), 0 to 1 with 3 decimals; "
                + "null without time in service", example = "0.117", nullable = true)
        BigDecimal utilizationRate,
        @Schema(description = "Share of the time in service not in MAINTENANCE (CHARGING counts as available, R21), "
                + "0 to 1 with 3 decimals; null without time in service", example = "0.800", nullable = true)
        BigDecimal availabilityRate,
        @Schema(description = "Availability target of the SLA (R21), 0 to 1 with 3 decimals", example = "0.900")
        BigDecimal availabilityTarget,
        @Schema(description = "Trips started on each day of the period up to today, days without trips included")
        List<DayTrips> tripsPerDay,
        @Schema(description = "Mean of closedAt - openedAt of the tickets closed in the period, in hours with 1 decimal; "
                + "null when no ticket was closed", example = "14.2", nullable = true)
        BigDecimal meanTimeToRepairHours) {

    /** Number of trips started on one day. */
    public record DayTrips(
            @Schema(example = "2026-12-01") LocalDate date,
            @Schema(example = "2") long count) {
    }
}
