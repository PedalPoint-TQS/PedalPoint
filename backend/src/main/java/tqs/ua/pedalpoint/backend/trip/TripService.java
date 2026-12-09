package tqs.ua.pedalpoint.backend.trip;

import java.time.Clock;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.booking.Booking;
import tqs.ua.pedalpoint.backend.booking.BookingRepository;
import tqs.ua.pedalpoint.backend.booking.BookingStatus;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.payment.ChargeService;
import tqs.ua.pedalpoint.backend.payment.ChargeService.Overtime;
import tqs.ua.pedalpoint.backend.rules.UsageRuleValues;
import tqs.ua.pedalpoint.backend.rules.UsageRulesService;

/** Starts a trip by unlocking an e-bike (US-06) and ends it at a hub (US-07). */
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

    public TripService(TripRepository tripRepository, BookingRepository bookingRepository,
            BikeRepository bikeRepository, HubRepository hubRepository, UsageRulesService usageRules,
            ChargeService chargeService, Clock clock) {
        this.tripRepository = tripRepository;
        this.bookingRepository = bookingRepository;
        this.bikeRepository = bikeRepository;
        this.hubRepository = hubRepository;
        this.usageRules = usageRules;
        this.chargeService = chargeService;
        this.clock = clock;
    }

    /**
     * Unlocks an e-bike. The e-bike assigned to the user's own confirmed booking is unlocked and the booking is
     * PICKED_UP (US-05, R6). Otherwise (R1, R7) only an AVAILABLE e-bike at or above the minimum battery can be
     * unlocked, and the user's confirmed bookings and active trips together must be below the limit. In both cases
     * the deposit is held (US-39, R15); when the gateway refuses it, nothing changes and the unlock is rejected.
     */
    @Transactional
    public TripDto start(String userEmail, String bikeCode) {
        Bike bike = bikeRepository.findByCode(bikeCode).orElseThrow(() -> new BikeNotFoundException(bikeCode));
        UsageRuleValues rules = usageRules.current();
        Optional<Booking> booking = bookingRepository.findByUserEmailAndStatusAndAssignedBikeId(
                userEmail, BookingStatus.CONFIRMED, bike.getId());
        if (booking.isPresent()) {
            booking.get().pickUp();
        } else {
            checkCanBeUnlocked(bike, rules.minBatteryToUse());
            long active = tripRepository.countByUserEmailAndStatus(userEmail, TripStatus.ACTIVE)
                    + bookingRepository.countByUserEmailAndStatus(userEmail, BookingStatus.CONFIRMED);
            if (active >= rules.maxActiveBookings()) {
                throw new TripRejectedException(ALREADY_ACTIVE);
            }
        }
        Hub startHub = bike.getHub();
        bike.startTrip();
        Trip trip = tripRepository.save(new Trip(userEmail, bike, startHub, clock.instant()));
        if (!chargeService.holdDeposit(userEmail, trip.getId())) {
            // rolls back the trip, the e-bike and the booking; the refused deposit stays recorded
            throw new TripRejectedException(DEPOSIT_NOT_HELD);
        }
        return TripDto.from(trip);
    }

    /**
     * Ends a trip when the last telemetry says the e-bike is locked at a hub with free docks (R9). Free docks:
     * capacity minus the e-bikes parked there that are not RETIRED. At a full hub the trip goes on and the nearest
     * hub with free docks is suggested. The e-bike is then AVAILABLE, or CHARGING below the minimum battery (R23).
     * The minutes over the included time are charged and the deposit is released (US-12, US-39).
     */
    @Transactional
    public TripDto end(String userEmail, Long tripId) {
        Trip trip = tripRepository.findById(tripId).orElseThrow(() -> new TripNotFoundException(tripId));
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
        Overtime overtime = chargeService.settle(userEmail, trip.getId(),
                Duration.between(trip.getStartedAt(), trip.getEndedAt()));
        trip.recordOvertime(overtime.minutes(), overtime.cost());
        return TripDto.from(trip);
    }

    /** The user's trips: the active one first, then the ended ones, the most recently ended first. */
    @Transactional(readOnly = true)
    public List<TripDto> findMine(String userEmail) {
        return tripRepository.findByUserEmail(userEmail).stream()
                .sorted(MOST_RELEVANT_FIRST)
                .map(TripDto::from)
                .toList();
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
}
