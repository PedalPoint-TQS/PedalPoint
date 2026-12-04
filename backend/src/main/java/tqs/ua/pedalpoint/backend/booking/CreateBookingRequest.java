package tqs.ua.pedalpoint.backend.booking;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import tqs.ua.pedalpoint.backend.bike.BikeType;

/** Body of POST /api/bookings: the hub, the e-bike type and the period. */
public record CreateBookingRequest(
        @Schema(example = "2") @NotNull Long hubId,
        @Schema(example = "E_BIKE") @NotNull BikeType bikeType,
        @Schema(example = "2026-12-07T10:00:00Z") @NotNull Instant startAt,
        @Schema(example = "2026-12-07T11:00:00Z") @NotNull Instant endAt) {
}
