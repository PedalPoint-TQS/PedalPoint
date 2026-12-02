package tqs.ua.pedalpoint.backend.rules;

import java.time.Clock;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rules of use of the service (US-28, R28). The university manager can replace the configured values; the saved
 * values are read every time, so a change applies to the bookings and trips created after it.
 */
@Service
@EnableConfigurationProperties(UsageRulesProperties.class)
public class UsageRulesService {

    private final UsageRulesRepository repository;
    private final UsageRuleValues defaults;
    private final Clock clock;

    public UsageRulesService(UsageRulesRepository repository, UsageRulesProperties properties, Clock clock) {
        this.repository = repository;
        this.clock = clock;
        try {
            this.defaults = validate(properties.toValues());
        } catch (InvalidUsageRulesException e) {
            throw new IllegalStateException("Invalid pedalpoint.rules configuration: " + e.getMessage(), e);
        }
    }

    /** The rules in force: the ones saved by the manager or, if none were saved, the configured ones. */
    @Transactional(readOnly = true)
    public UsageRuleValues current() {
        return repository.findById(UsageRules.ID).map(UsageRules::values).orElse(defaults);
    }

    @Transactional(readOnly = true)
    public int minBatteryToUse() {
        return current().minBatteryToUse();
    }

    /** Replaces all the rules. Nothing changes if any value is invalid. */
    @Transactional
    public UsageRuleValues update(UsageRuleValues values) {
        validate(values);
        repository.findById(UsageRules.ID).ifPresentOrElse(
                saved -> saved.replaceWith(values, clock.instant()),
                () -> repository.save(new UsageRules(values, clock.instant())));
        return values;
    }

    private static UsageRuleValues validate(UsageRuleValues values) {
        requirePositive("maxTripDurationMinutes", values.maxTripDurationMinutes());
        requirePositive("maxBookingAdvanceDays", values.maxBookingAdvanceDays());
        requirePositive("bookingGraceMinutes", values.bookingGraceMinutes());
        if (values.minBatteryToUse() < 0 || values.minBatteryToUse() > 100) {
            throw new InvalidUsageRulesException("minBatteryToUse must be between 0 and 100");
        }
        requirePositive("maxActiveBookings", values.maxActiveBookings());
        return values;
    }

    private static void requirePositive(String rule, int value) {
        if (value <= 0) {
            throw new InvalidUsageRulesException(rule + " must be greater than 0");
        }
    }
}
