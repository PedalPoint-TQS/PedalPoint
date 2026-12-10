package tqs.ua.pedalpoint.backend.trip;

import java.math.BigDecimal;
import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

/** A trip as returned by the API; the end hub, the end time and the overtime are null while the trip is active. */
public record TripDto(
        @Schema(example = "12") Long id,
        @Schema(example = "PP-E001") String bikeCode,
        @Schema(example = "Residências") String startHub,
        @Schema(example = "2026-12-07T09:00:00Z") Instant startedAt,
        @Schema(example = "Biblioteca", nullable = true) String endHub,
        @Schema(example = "2026-12-07T09:20:00Z", nullable = true) Instant endedAt,
        @Schema(example = "ACTIVE") TripStatus status,
        @Schema(example = "10", nullable = true, description = "Minutes over the included time") Integer overtimeMinutes,
        @Schema(example = "1.00", nullable = true, description = "Price of the overtime minutes, in EUR")
        BigDecimal overtimeCost) {

    static TripDto from(Trip trip) {
        return new TripDto(trip.getId(), trip.getBike().getCode(), trip.getStartHub().getName(),
                trip.getStartedAt(), trip.getEndHub() == null ? null : trip.getEndHub().getName(),
                trip.getEndedAt(), trip.getStatus(), trip.getOvertimeMinutes(), trip.getOvertimeCost());
    }
}
