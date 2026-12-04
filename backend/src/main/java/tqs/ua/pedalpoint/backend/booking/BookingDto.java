package tqs.ua.pedalpoint.backend.booking;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;
import tqs.ua.pedalpoint.backend.bike.BikeType;

/** A booking as returned by the API; {@code assignedBike} is null until 10 minutes before the start. */
public record BookingDto(
        @Schema(example = "7") Long id,
        @Schema(example = "Biblioteca") String hub,
        @Schema(example = "E_BIKE") BikeType bikeType,
        @Schema(example = "2026-12-07T10:00:00Z") Instant startAt,
        @Schema(example = "2026-12-07T11:00:00Z") Instant endAt,
        @Schema(example = "CONFIRMED") BookingStatus status,
        @Schema(example = "PP-E001", nullable = true) String assignedBike) {

    static BookingDto from(Booking booking) {
        return new BookingDto(booking.getId(), booking.getHub().getName(), booking.getBikeType(),
                booking.getStartAt(), booking.getEndAt(), booking.getStatus(),
                booking.getAssignedBike() == null ? null : booking.getAssignedBike().getCode());
    }
}
