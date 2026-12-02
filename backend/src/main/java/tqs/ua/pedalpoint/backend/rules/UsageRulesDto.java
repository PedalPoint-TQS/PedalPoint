package tqs.ua.pedalpoint.backend.rules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** The rules of use, as read and written by the university manager. All fields are required on update. */
public record UsageRulesDto(
        @Schema(description = "Maximum trip duration, in minutes; also the longest booking period", example = "120")
        @NotNull Integer maxTripDurationMinutes,
        @Schema(description = "How many days ahead a booking can start", example = "7")
        @NotNull Integer maxBookingAdvanceDays,
        @Schema(description = "Minutes after the start of a booking during which the e-bike can be picked up",
                example = "10")
        @NotNull Integer bookingGraceMinutes,
        @Schema(description = "Minimum battery, in percent, to book or unlock an e-bike", example = "20",
                minimum = "0", maximum = "100")
        @NotNull Integer minBatteryToUse,
        @Schema(description = "Active bookings or trips a user can have at the same time", example = "1")
        @NotNull Integer maxActiveBookings) {

    static UsageRulesDto from(UsageRuleValues values) {
        return new UsageRulesDto(values.maxTripDurationMinutes(), values.maxBookingAdvanceDays(),
                values.bookingGraceMinutes(), values.minBatteryToUse(), values.maxActiveBookings());
    }

    UsageRuleValues toValues() {
        return new UsageRuleValues(maxTripDurationMinutes, maxBookingAdvanceDays, bookingGraceMinutes,
                minBatteryToUse, maxActiveBookings);
    }
}
