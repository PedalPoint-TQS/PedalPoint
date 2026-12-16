package tqs.ua.pedalpoint.backend.payment;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import tqs.ua.pedalpoint.backend.payment.PaymentGateway.GatewayResult;

/**
 * The money of a trip, through the {@link PaymentGateway} (NFR4): the deposit is held when the e-bike is unlocked
 * (US-39, R15) and released when the trip ends; the minutes over the included time are charged then (US-12, R12).
 *
 * <p>The gateway is a remote call that cannot be rolled back, so it is never called inside a database transaction
 * (PDP-470): a slow gateway does not keep rows locked, and a rollback never hides a payment that went through. The
 * methods that call it refuse to run inside one.
 */
@Service
@EnableConfigurationProperties(PaymentProperties.class)
public class ChargeService {

    private static final Logger LOG = LoggerFactory.getLogger(ChargeService.class);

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
     * Holds the deposit for an unlock, before the trip is saved. Empty when the gateway refuses it: the refused
     * deposit is recorded (without a trip) and the caller must not start the trip. Otherwise the caller saves it with
     * {@link #recordDeposit} in the transaction that starts the trip, or gives it back with {@link #cancelDeposit}.
     */
    public Optional<HeldDeposit> holdDeposit(String userEmail, String bikeCode) {
        requireNoTransaction();
        BigDecimal amount = properties.deposit();
        GatewayResult result = gateway.hold(userEmail, amount, "Deposit for unlocking " + bikeCode);
        Instant now = clock.instant();
        if (!result.approved()) {
            failedCharges.record(Charge.deposit(userEmail, null, amount, null, now));
            return Optional.empty();
        }
        return Optional.of(new HeldDeposit(userEmail, amount, result.reference(), now));
    }

    /** Saves a held deposit with its trip, in the transaction that starts the trip. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordDeposit(Long tripId, HeldDeposit deposit) {
        chargeRepository.save(Charge.deposit(deposit.userEmail(), tripId, deposit.amount(), deposit.reference(),
                deposit.heldAt()));
    }

    /**
     * The unlock failed after the deposit was held (for example, the e-bike was taken meanwhile): the hold is
     * released. It is recorded without a trip, RELEASED, or still HELD when the gateway did not release it.
     */
    public void cancelDeposit(HeldDeposit deposit) {
        requireNoTransaction();
        Charge charge = Charge.deposit(deposit.userEmail(), null, deposit.amount(), deposit.reference(),
                deposit.heldAt());
        releaseOrKeep(charge, "an unlock that failed");
    }

    /** The overtime of a trip of this duration: the minutes over the included time and their cost. */
    public Overtime overtimeOf(Duration duration) {
        int minutes = properties.overtimeMinutes(duration);
        return new Overtime(minutes, properties.overtimeCost(minutes));
    }

    /**
     * Settles a trip after the transaction that ended it: charges the overtime, if any, and releases the deposit.
     * A refused overtime charge is recorded as FAILED. A deposit the gateway does not release stays HELD, so it is
     * never shown as given back when it was not.
     */
    public void settle(String userEmail, Long tripId, Overtime overtime) {
        requireNoTransaction();
        if (overtime.minutes() > 0 && overtime.cost().signum() > 0) {
            GatewayResult result = gateway.charge(userEmail, overtime.cost(),
                    overtime.minutes() + " overtime minutes of trip " + tripId);
            chargeRepository.save(Charge.overtime(userEmail, tripId, overtime.minutes(), overtime.cost(),
                    result.approved() ? result.reference() : null, clock.instant()));
        }
        chargeRepository.findByTripIdAndTypeAndStatus(tripId, ChargeType.DEPOSIT, ChargeStatus.HELD)
                .ifPresent(deposit -> releaseOrKeep(deposit, "trip " + tripId));
    }

    private void releaseOrKeep(Charge deposit, String of) {
        GatewayResult result = gateway.release(deposit.getGatewayReference());
        if (result.approved()) {
            deposit.release(clock.instant());
        } else {
            LOG.warn("The gateway did not release the deposit {} of {}: it stays HELD", deposit.getGatewayReference(),
                    of);
        }
        chargeRepository.save(deposit);
    }

    private static void requireNoTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("The payment gateway must not be called inside a database transaction");
        }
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

    /** A deposit the gateway holds for an unlock whose trip is not saved yet. */
    public record HeldDeposit(String userEmail, BigDecimal amount, String reference, Instant heldAt) {
    }
}
