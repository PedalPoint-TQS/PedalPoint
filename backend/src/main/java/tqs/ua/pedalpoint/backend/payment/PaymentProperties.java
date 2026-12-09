package tqs.ua.pedalpoint.backend.payment;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Prices of a trip (R12, R15): the deposit held while the trip is active, the minutes each trip includes and the
 * price of each extra minute. Set under {@code pedalpoint.payments}.
 */
@ConfigurationProperties("pedalpoint.payments")
public record PaymentProperties(BigDecimal deposit, int includedMinutes, BigDecimal overtimePerMinute) {

    public PaymentProperties {
        if (deposit == null || deposit.signum() <= 0) {
            throw new IllegalArgumentException("pedalpoint.payments.deposit must be greater than 0");
        }
        if (includedMinutes < 0) {
            throw new IllegalArgumentException("pedalpoint.payments.included-minutes must not be negative");
        }
        if (overtimePerMinute == null || overtimePerMinute.signum() < 0) {
            throw new IllegalArgumentException("pedalpoint.payments.overtime-per-minute must not be negative");
        }
        deposit = deposit.setScale(2, RoundingMode.HALF_UP);
        overtimePerMinute = overtimePerMinute.setScale(2, RoundingMode.HALF_UP);
    }

    /** Whole minutes of the trip over the included time, never below zero: 46 min with 45 included is 1. */
    public int overtimeMinutes(Duration trip) {
        return (int) Math.max(0, trip.toMinutes() - includedMinutes);
    }

    /** Price of the overtime minutes. */
    public BigDecimal overtimeCost(int minutes) {
        return overtimePerMinute.multiply(BigDecimal.valueOf(minutes)).setScale(2, RoundingMode.HALF_UP);
    }
}
