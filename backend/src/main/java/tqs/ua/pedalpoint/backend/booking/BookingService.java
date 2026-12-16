package tqs.ua.pedalpoint.backend.booking;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.HubNotFoundException;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.rules.UsageRuleValues;
import tqs.ua.pedalpoint.backend.rules.UsageRulesService;
import tqs.ua.pedalpoint.backend.trip.TripRepository;
import tqs.ua.pedalpoint.backend.trip.TripStatus;

/**
 * Bookings of an e-bike type at a hub for a period (US-05, R4-R7). A booking is accepted while the hub has enough
 * usable e-bikes of the type for all the confirmed bookings that overlap it. A concrete e-bike is assigned (and
 * RESERVED) 10 minutes before the start, and the booking expires when it is not picked up within the grace period.
 */
@Service
public class BookingService {

    static final String START_IN_FUTURE = "The booking must start in the future";
    static final String END_AFTER_START = "The booking must end after it starts";
    static final String NO_EBIKES = "No e-bikes of this type are free at this hub for this period";
    static final String ALREADY_ACTIVE = "You already have an active booking or trip";
    static final String NOT_CONFIRMED = "Only a confirmed booking can be cancelled";

    /** R6: how long before the start an e-bike is assigned to the booking. */
    static final Duration ASSIGNMENT_LEAD = Duration.ofMinutes(10);

    /** States of the e-bikes that can serve a booking: in use, in maintenance or retired e-bikes do not count. */
    private static final EnumSet<BikeState> USABLE_STATES =
            EnumSet.of(BikeState.AVAILABLE, BikeState.RESERVED, BikeState.CHARGING);

    private final BookingRepository bookingRepository;
    private final BikeRepository bikeRepository;
    private final HubRepository hubRepository;
    private final TripRepository tripRepository;
    private final UsageRulesService usageRules;
    private final Clock clock;
    private final int chargePercentPerMinute;

    public BookingService(BookingRepository bookingRepository, BikeRepository bikeRepository,
            HubRepository hubRepository, TripRepository tripRepository, UsageRulesService usageRules, Clock clock,
            @Value("${pedalpoint.charging.percent-per-minute:1}") int chargePercentPerMinute) {
        this.bookingRepository = bookingRepository;
        this.bikeRepository = bikeRepository;
        this.hubRepository = hubRepository;
        this.tripRepository = tripRepository;
        this.usageRules = usageRules;
        this.clock = clock;
        this.chargePercentPerMinute = chargePercentPerMinute;
    }

    /**
     * Creates a confirmed booking, or explains why it cannot be made. The hub is locked first, so the bookings at a hub
     * are made one at a time: two users cannot both pass the availability check for the last free e-bike.
     */
    @Transactional
    public BookingDto create(String userEmail, CreateBookingRequest request) {
        Hub hub = hubRepository.findByIdForUpdate(request.hubId())
                .orElseThrow(() -> new HubNotFoundException(request.hubId()));
        UsageRuleValues rules = usageRules.current();
        Instant now = clock.instant();
        checkPeriod(request.startAt(), request.endAt(), now, rules);
        if (activeBookingsAndTrips(userEmail) >= rules.maxActiveBookings()) {
            throw new BookingRejectedException(ALREADY_ACTIVE);
        }
        long usable = usableBikes(hub, request, now, rules.minBatteryToUse());
        long overlapping = bookingRepository.countOverlapping(hub.getId(), request.bikeType(), BookingStatus.CONFIRMED,
                request.startAt(), request.endAt());
        if (overlapping >= usable) {
            throw new BookingRejectedException(NO_EBIKES);
        }
        Booking booking = bookingRepository.save(
                new Booking(userEmail, hub, request.bikeType(), request.startAt(), request.endAt(), now,
                        rules.bookingGraceMinutes()));
        if (isDueForAssignment(booking, now)) {
            assignBike(booking, rules.minBatteryToUse());
        }
        return BookingDto.from(booking);
    }

    /** The user's bookings, the earliest first. */
    @Transactional(readOnly = true)
    public List<BookingDto> findMine(String userEmail) {
        return bookingRepository.findByUserEmailOrderByStartAtAsc(userEmail).stream().map(BookingDto::from).toList();
    }

    /** Cancels a confirmed booking of the user; an assigned e-bike becomes AVAILABLE again. */
    @Transactional
    public BookingDto cancel(String userEmail, Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new BookingNotFoundException(bookingId));
        if (!booking.belongsTo(userEmail)) {
            throw new NotYourBookingException();
        }
        if (!booking.isConfirmed()) {
            throw new BookingRejectedException(NOT_CONFIRMED);
        }
        booking.cancel();
        return BookingDto.from(booking);
    }

    /**
     * Expires the bookings not picked up within their grace period after the start, then assigns an e-bike to the
     * bookings that start within the next 10 minutes. Run every minute by {@link BookingScheduler}.
     */
    @Transactional
    public void processDue() {
        Instant now = clock.instant();
        UsageRuleValues rules = usageRules.current();
        // each booking keeps the grace period of the rules in force when it was created (R28)
        bookingRepository.findByStatusAndStartAtBefore(BookingStatus.CONFIRMED, now).stream()
                .filter(booking -> booking.isOverdueAt(now))
                .forEach(Booking::expire);
        bookingRepository.findByStatusAndAssignedBikeIsNullAndStartAtLessThanEqual(BookingStatus.CONFIRMED,
                now.plus(ASSIGNMENT_LEAD)).forEach(booking -> assignBike(booking, rules.minBatteryToUse()));
    }

    private static void checkPeriod(Instant start, Instant end, Instant now, UsageRuleValues rules) {
        if (!start.isAfter(now)) {
            throw new InvalidBookingPeriodException(START_IN_FUTURE);
        }
        if (start.isAfter(now.plus(Duration.ofDays(rules.maxBookingAdvanceDays())))) {
            throw new InvalidBookingPeriodException(tooFarAhead(rules.maxBookingAdvanceDays()));
        }
        if (!end.isAfter(start)) {
            throw new InvalidBookingPeriodException(END_AFTER_START);
        }
        if (Duration.between(start, end).compareTo(Duration.ofMinutes(rules.maxTripDurationMinutes())) > 0) {
            throw new InvalidBookingPeriodException(tooLong(rules.maxTripDurationMinutes()));
        }
    }

    /** R7: confirmed bookings and active trips count together. */
    private long activeBookingsAndTrips(String userEmail) {
        return bookingRepository.countByUserEmailAndStatus(userEmail, BookingStatus.CONFIRMED)
                + tripRepository.countByUserEmailAndStatus(userEmail, TripStatus.ACTIVE);
    }

    /**
     * E-bikes of the type at the hub that can serve the booking: AVAILABLE, RESERVED or CHARGING, with at least the
     * minimum battery by the start of the period, counting the charge they get until then (R1, R23).
     */
    private long usableBikes(Hub hub, CreateBookingRequest request, Instant now, int minBattery) {
        long minutesUntilStart = Math.max(0, Duration.between(now, request.startAt()).toMinutes());
        return bikeRepository.findByHubIdAndTypeAndStateIn(hub.getId(), request.bikeType(), USABLE_STATES).stream()
                .filter(bike -> batteryAt(bike, minutesUntilStart) >= minBattery)
                .count();
    }

    private long batteryAt(Bike bike, long minutesFromNow) {
        return Math.min(100, bike.getBatteryLevel() + chargePercentPerMinute * minutesFromNow);
    }

    private static boolean isDueForAssignment(Booking booking, Instant now) {
        return !booking.getStartAt().isAfter(now.plus(ASSIGNMENT_LEAD));
    }

    /** Assigns the most charged AVAILABLE e-bike; when there is none yet, the next run tries again. */
    private void assignBike(Booking booking, int minBattery) {
        bikeRepository.findFirstByHubIdAndTypeAndStateAndBatteryLevelGreaterThanEqualOrderByBatteryLevelDescCodeAsc(
                booking.getHub().getId(), booking.getBikeType(), BikeState.AVAILABLE, minBattery)
                .ifPresent(booking::assign);
    }

    private static String tooFarAhead(int days) {
        return "Bookings can be made up to " + days + (days == 1 ? " day" : " days") + " ahead";
    }

    private static String tooLong(int minutes) {
        String duration;
        if (minutes % 60 == 0) {
            int hours = minutes / 60;
            duration = hours + (hours == 1 ? " hour" : " hours");
        } else {
            duration = minutes + " minutes";
        }
        return "A booking cannot be longer than " + duration;
    }
}
