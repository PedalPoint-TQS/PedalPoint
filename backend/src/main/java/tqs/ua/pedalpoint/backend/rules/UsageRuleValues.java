package tqs.ua.pedalpoint.backend.rules;

/**
 * The rules of use of the service (US-28). Validated by {@link UsageRulesService}.
 *
 * @param maxTripDurationMinutes maximum trip duration; also the longest booking period (R4, R10)
 * @param maxBookingAdvanceDays  how many days ahead a booking can start (R4)
 * @param bookingGraceMinutes    how long after the start the booked e-bike can be picked up (R6)
 * @param minBatteryToUse        minimum battery, in percent, to book or unlock an e-bike (R1)
 * @param maxActiveBookings      active bookings or trips a user can have at the same time (R7)
 */
public record UsageRuleValues(int maxTripDurationMinutes, int maxBookingAdvanceDays, int bookingGraceMinutes,
        int minBatteryToUse, int maxActiveBookings) {
}
