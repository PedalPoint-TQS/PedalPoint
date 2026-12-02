package tqs.ua.pedalpoint.backend.rules;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** The rules saved by the university manager. There is at most one row; without it the configured values apply. */
@Entity
@Table(name = "usage_rules")
public class UsageRules {

    static final int ID = 1;

    @Id
    private Integer id;

    @Column(name = "max_trip_duration_minutes", nullable = false)
    private int maxTripDurationMinutes;

    @Column(name = "max_booking_advance_days", nullable = false)
    private int maxBookingAdvanceDays;

    @Column(name = "booking_grace_minutes", nullable = false)
    private int bookingGraceMinutes;

    @Column(name = "min_battery_to_use", nullable = false)
    private int minBatteryToUse;

    @Column(name = "max_active_bookings", nullable = false)
    private int maxActiveBookings;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UsageRules() {
        // for JPA
    }

    UsageRules(UsageRuleValues values, Instant at) {
        this.id = ID;
        replaceWith(values, at);
    }

    void replaceWith(UsageRuleValues values, Instant at) {
        this.maxTripDurationMinutes = values.maxTripDurationMinutes();
        this.maxBookingAdvanceDays = values.maxBookingAdvanceDays();
        this.bookingGraceMinutes = values.bookingGraceMinutes();
        this.minBatteryToUse = values.minBatteryToUse();
        this.maxActiveBookings = values.maxActiveBookings();
        this.updatedAt = at;
    }

    UsageRuleValues values() {
        return new UsageRuleValues(maxTripDurationMinutes, maxBookingAdvanceDays, bookingGraceMinutes,
                minBatteryToUse, maxActiveBookings);
    }

    Instant getUpdatedAt() {
        return updatedAt;
    }
}
