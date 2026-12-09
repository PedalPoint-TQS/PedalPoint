package tqs.ua.pedalpoint.backend.payment;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tqs.ua.pedalpoint.backend.payment.PaymentGateway.GatewayResult;

/**
 * The money of a trip, through the {@link PaymentGateway} (NFR4): the deposit is held when the e-bike is unlocked
 * (US-39, R15) and released when the trip ends; the minutes over the included time are charged then (US-12, R12).
 */
@Service
@EnableConfigurationProperties(PaymentProperties.class)
public class ChargeService {

    private final ChargeRepository chargeRepository;
    private final FailedChargeRecorder failedCharges;
    private final PaymentGateway gateway;
    private final PaymentProperties properties;
    private final Clock clock;

    public ChargeService(ChargeRepository chargeRepository, FailedChargeRecorder failedCharges,
            PaymentGateway gateway, PaymentProperties properties, Clock clock) {
        this.chargeRepository = chargeRepository;
        this.failedCharges = failedCharges;
        this.gateway = gateway;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Holds the deposit for a trip that is starting. Returns false when the gateway refuses it: the refused deposit
     * is recorded anyway (in its own transaction) and the caller must not start the trip.
     */
    @Transactional
    public boolean holdDeposit(String userEmail, Long tripId) {
        BigDecimal amount = properties.deposit();
        GatewayResult result = gateway.hold(userEmail, amount, "Deposit for trip " + tripId);
        Instant now = clock.instant();
        if (!result.approved()) {
            failedCharges.record(Charge.deposit(userEmail, null, amount, null, now));
            return false;
        }
        chargeRepository.save(Charge.deposit(userEmail, tripId, amount, result.reference(), now));
        return true;
    }

    /**
     * Settles a trip that just ended: charges the overtime, if any, and releases the deposit. A refused overtime
     * charge is recorded as FAILED and does not keep the trip open.
     */
    @Transactional
    public Overtime settle(String userEmail, Long tripId, Duration duration) {
        int minutes = properties.overtimeMinutes(duration);
        BigDecimal cost = properties.overtimeCost(minutes);
        Instant now = clock.instant();
        if (minutes > 0 && cost.signum() > 0) {
            GatewayResult result = gateway.charge(userEmail, cost, minutes + " overtime minutes of trip " + tripId);
            chargeRepository.save(Charge.overtime(userEmail, tripId, minutes, cost,
                    result.approved() ? result.reference() : null, now));
        }
        chargeRepository.findByTripIdAndTypeAndStatus(tripId, ChargeType.DEPOSIT, ChargeStatus.HELD)
                .ifPresent(deposit -> {
                    gateway.release(deposit.getGatewayReference());
                    deposit.release(now);
                });
        return new Overtime(minutes, cost);
    }

    /** GET /api/me/charges: only the charges of the logged-in user (NFR3), the most recent first. */
    @Transactional(readOnly = true)
    public List<ChargeDto> mine(String userEmail) {
        return chargeRepository.findByUserEmailOrderByCreatedAtDescIdDesc(userEmail).stream()
                .map(ChargeDto::from).toList();
    }

    /** The overtime of an ended trip. */
    public record Overtime(int minutes, BigDecimal cost) {
    }
}
