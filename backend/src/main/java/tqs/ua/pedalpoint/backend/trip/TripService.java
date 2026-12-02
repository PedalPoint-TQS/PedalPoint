package tqs.ua.pedalpoint.backend.trip;

import java.time.Clock;
import java.util.Comparator;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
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

    private final TripRepository tripRepository;
    private final BikeRepository bikeRepository;
    private final HubRepository hubRepository;
    private final UsageRulesService usageRules;
    private final Clock clock;

    public TripService(TripRepository tripRepository, BikeRepository bikeRepository, HubRepository hubRepository,
            UsageRulesService usageRules, Clock clock) {
        this.tripRepository = tripRepository;
        this.bikeRepository = bikeRepository;
        this.hubRepository = hubRepository;
        this.usageRules = usageRules;
        this.clock = clock;
    }

    /**
     * Unlocks an e-bike without a booking (R1, R7). Only an AVAILABLE e-bike at or above the minimum battery can be
     * unlocked, and the user must be below the limit of active bookings or trips.
     * Unlocking the e-bike assigned to the user's own booking comes with bookings (US-05).
     */
    @Transactional
    public TripDto start(String userEmail, String bikeCode) {
        Bike bike = bikeRepository.findByCode(bikeCode).orElseThrow(() -> new BikeNotFoundException(bikeCode));
        UsageRuleValues rules = usageRules.current();
        checkCanBeUnlocked(bike, rules.minBatteryToUse());
        if (tripRepository.countByUserEmailAndStatus(userEmail, TripStatus.ACTIVE) >= rules.maxActiveBookings()) {
            throw new TripRejectedException(ALREADY_ACTIVE);
        }
        Hub startHub = bike.getHub();
        bike.startTrip();
        Trip trip = tripRepository.save(new Trip(userEmail, bike, startHub, clock.instant()));
        return TripDto.from(trip);
    }

    /**
     * Ends a trip when the last telemetry says the e-bike is locked at a hub with free docks (R9). Free docks:
     * capacity minus the e-bikes parked there that are not RETIRED. At a full hub the trip goes on and the nearest
     * hub with free docks is suggested. The e-bike is then AVAILABLE, or CHARGING below the minimum battery (R23).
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
        return TripDto.from(trip);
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
