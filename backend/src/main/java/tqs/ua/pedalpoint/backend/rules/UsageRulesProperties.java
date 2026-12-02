package tqs.ua.pedalpoint.backend.rules;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Initial rules of use ({@code pedalpoint.rules}), used until the university manager saves new values. */
@ConfigurationProperties("pedalpoint.rules")
public record UsageRulesProperties(int maxTripDurationMinutes, int maxBookingAdvanceDays, int bookingGraceMinutes,
        int minBatteryToUse, int maxActiveBookings) {

    UsageRuleValues toValues() {
        return new UsageRuleValues(maxTripDurationMinutes, maxBookingAdvanceDays, bookingGraceMinutes,
                minBatteryToUse, maxActiveBookings);
    }
}
