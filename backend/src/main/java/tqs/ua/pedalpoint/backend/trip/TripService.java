package tqs.ua.pedalpoint.backend.trip;

import java.time.Clock;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.booking.Booking;
import tqs.ua.pedalpoint.backend.booking.BookingRepository;
import tqs.ua.pedalpoint.backend.booking.BookingStatus;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.payment.ChargeService;
import tqs.ua.pedalpoint.backend.payment.ChargeService.HeldDeposit;
import tqs.ua.pedalpoint.backend.payment.ChargeService.Overtime;
import tqs.ua.pedalpoint.backend.rules.UsageRuleValues;
import tqs.ua.pedalpoint.backend.rules.UsageRulesService;

/**
 * Starts a trip by unlocking an e-bike (US-06) and ends it at a hub (US-07). The payment gateway is called between
 * transactions, never inside one (PDP-470); the transactions are written out with a {@link TransactionTemplate}.
 */
@Service
public class TripService {

    static final String CHARGING = "This e-bike is charging";
    static final String NOT_AVAILABLE = "This e-bike is not available";
    static final String RESERVED = "This e-bike is reserved";
    static final String ALREADY_ACTIVE = "You already have an active booking or trip";
    static final String LOCK_AT_HUB = "Lock the e-bike at a hub to end the trip";
    static final String HUB_FULL = "This hub is full";
    static final String ALREADY_ENDED = "This trip has already ended";
    static final String DEPOSIT_NOT_HELD = "The deposit could not be held";

    /** Active trip first, then the most recently ended (the start time breaks ties). */
    private static final Comparator<Trip> MOST_RELEVANT_FIRST = Comparator
            .comparing(Trip::isActive).reversed()
            .thenComparing(Trip::getEndedAt, Comparator.nullsFirst(Comparator.reverseOrder()))
            .thenComparing(Trip::getStartedAt, Comparator.reverseOrder());

    private final TripRepository tripRepository;
    private final BookingRepository bookingRepository;
    private final BikeRepository bikeRepository;
    private final HubRepository hubRepository;
    private final UsageRulesService usageRules;
    private final ChargeService chargeService;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final TransactionTemplate readOnlyTransaction;

    public TripService(TripRepository tripRepository, BookingRepository bookingRepository,
            BikeRepository bikeRepository, HubRepository hubRepository, UsageRulesService usageRules,
            ChargeService chargeService, Clock clock, PlatformTransactionManager transactionManager) {
        this.tripRepository = tripRepository;
        this.bookingRepository = bookingRepository;
        this.bikeRepository = bikeRepository;
        this.hubRepository = hubRepository;
        this.usageRules = usageRules;
        this.chargeService = chargeService;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
        this.readOnlyTransaction = new TransactionTemplate(transactionManager);
        this.readOnlyTransaction.setReadOnly(true);
    }

    /**
     * Unlocks an e-bike. The e-bike assigned to the user's own confirmed booking is unlocked and the booking is
     * PICKED_UP (US-05, R6). Otherwise (R1, R7) only an AVAILABLE e-bike at or above the minimum battery can be
     * unlocked, and the user's confirmed bookings and active trips together must be below the limit. In both cases
     * the deposit is held (US-39, R15); when the gateway refuses it, nothing changes and the unlock is rejected.
     *
     * <p>The unlock is checked first, so no deposit is held for an unlock that is rejected anyway. The deposit is
     * held outside any transaction; the trip is then started in one transaction, which checks the unlock again (the
     * e-bike may have been taken meanwhile). When that transaction fails, the deposit is given back.
     */
    public TripDto start(String userEmail, String bikeCode) {
        readOnlyTransaction.executeWithoutResult(status -> checkUnlock(userEmail, bikeCode));
        HeldDeposit deposit = chargeService.holdDeposit(userEmail, bikeCode)
                .orElseThrow(() -> new TripRejectedException(DEPOSIT_NOT_HELD));
        try {
            return Objects.requireNonNull(transaction.execute(status -> startTrip(userEmail, bikeCode, deposit)));
        } catch (RuntimeException e) {
            chargeService.cancelDeposit(deposit);
            throw e;
        }
    }

    /**
     * Ends a trip when the last telemetry says the e-bike is locked at a hub with free docks (R9). Free docks:
     * capacity minus the e-bikes parked there that are not RETIRED. At a full hub the trip goes on and the nearest
     * hub with free docks is suggested. The e-bike is then AVAILABLE, or CHARGING below the minimum battery (R23).
     * The minutes over the included time are charged and the deposit is released (US-12, US-39).
     *
     * <p>The trip row is locked while it is ended, so the same trip ended twice at the same time ends once: the second
     * request waits and is rejected. Only the request that ended it settles it, after the commit, so the overtime is
     * charged once and the gateway is not called inside the transaction.
     */
    public TripDto end(String userEmail, Long tripId) {
        EndedTrip ended = Objects.requireNonNull(transaction.execute(status -> endTrip(userEmail, tripId)));
        chargeService.settle(userEmail, tripId, ended.overtime());
        return ended.trip();
    }

    /** The user's trips: the active one first, then the ended ones, the most recently ended first. */
    @Transactional(readOnly = true)
    public List<TripDto> findMine(String userEmail) {
        return tripRepository.findByUserEmail(userEmail).stream()
                .sorted(MOST_RELEVANT_FIRST)
                .map(TripDto::from)
                .toList();
    }

    /** The e-bike to unlock and the user's booking it is assigned to, if any; throws when it cannot be unlocked. */
    private Unlock checkUnlock(String userEmail, String bikeCode) {
        Bike bike = bikeRepository.findByCode(bikeCode).orElseThrow(() -> new BikeNotFoundException(bikeCode));
        UsageRuleValues rules = usageRules.current();
        Optional<Booking> booking = bookingRepository.findByUserEmailAndStatusAndAssignedBikeId(
                userEmail, BookingStatus.CONFIRMED, bike.getId());
        if (booking.isEmpty()) {
            checkCanBeUnlocked(bike, rules.minBatteryToUse());
            long active = tripRepository.countByUserEmailAndStatus(userEmail, TripStatus.ACTIVE)
                    + bookingRepository.countByUserEmailAndStatus(userEmail, BookingStatus.CONFIRMED);
            if (active >= rules.maxActiveBookings()) {
                throw new TripRejectedException(ALREADY_ACTIVE);
            }
        }
        return new Unlock(bike, booking);
    }

    private TripDto startTrip(String userEmail, String bikeCode, HeldDeposit deposit) {
        Unlock unlock = checkUnlock(userEmail, bikeCode);
        unlock.booking().ifPresent(Booking::pickUp);
        Bike bike = unlock.bike();
        Hub startHub = bike.getHub();
        bike.startTrip();
        Trip trip = tripRepository.save(new Trip(userEmail, bike, startHub, clock.instant()));
        chargeService.recordDeposit(trip.getId(), deposit);
        return TripDto.from(trip);
    }

    private EndedTrip endTrip(String userEmail, Long tripId) {
        Trip trip = tripRepository.findByIdForUpdate(tripId).orElseThrow(() -> new TripNotFoundException(tripId));
        if (!trip.belongsTo(userEmail)) {
            throw new NotYourTripException();
        }
        if (!trip.isActive()) {
            throw new TripRejectedException(ALREADY_ENDED);
        }
        Bike bike = trip.getBike();
        if (!bike.isLockedAtHub()) {
            throw new TripRejectedException(LOCK_AT_HUB);
        }
        Hub hub = bike.getReportedHub();
        if (!hasFreeDocks(hub)) {
            throw new HubFullException(nearestHubWithFreeDocks(hub));
        }
        bike.endTripAt(hub, usageRules.minBatteryToUse());
        trip.end(hub, clock.instant());
        Overtime overtime = chargeService.overtimeOf(Duration.between(trip.getStartedAt(), trip.getEndedAt()));
        trip.recordOvertime(overtime.minutes(), overtime.cost());
        return new EndedTrip(TripDto.from(trip), overtime);
    }

    private static void checkCanBeUnlocked(Bike bike, int minBattery) {
        BikeState state = bike.getState();
        if (state == BikeState.CHARGING || (state == BikeState.AVAILABLE && bike.getBatteryLevel() < minBattery)) {
            throw new TripRejectedException(CHARGING);
        }
        if (state == BikeState.RESERVED) {
            throw new TripRejectedException(RESERVED);
        }
        if (state != BikeState.AVAILABLE) {
            throw new TripRejectedException(NOT_AVAILABLE);
        }
    }

    private boolean hasFreeDocks(Hub hub) {
        return bikeRepository.countByHubIdAndStateNot(hub.getId(), BikeState.RETIRED) < hub.getCapacity();
    }

    private String nearestHubWithFreeDocks(Hub fullHub) {
        if (!fullHub.hasLocation()) {
            return null;
        }
        return hubRepository.findAll().stream()
                .filter(hub -> !hub.getName().equals(fullHub.getName()) && hub.hasLocation())
                .filter(this::hasFreeDocks)
                .min(Comparator.comparingDouble(fullHub::distanceTo))
                .map(Hub::getName)
                .orElse(null);
    }

    private record Unlock(Bike bike, Optional<Booking> booking) {
    }

    private record EndedTrip(TripDto trip, Overtime overtime) {
    }
}
