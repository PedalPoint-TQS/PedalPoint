package tqs.ua.pedalpoint.backend.bike;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import jakarta.persistence.EntityManagerFactory;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestConstructor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import tqs.ua.pedalpoint.backend.TestcontainersConfiguration;
import tqs.ua.pedalpoint.backend.bdd.ScenarioClock;
import tqs.ua.pedalpoint.backend.booking.BookingDto;
import tqs.ua.pedalpoint.backend.booking.BookingRepository;
import tqs.ua.pedalpoint.backend.booking.BookingService;
import tqs.ua.pedalpoint.backend.booking.CreateBookingRequest;
import tqs.ua.pedalpoint.backend.fleet.FleetBikeDto;
import tqs.ua.pedalpoint.backend.fleet.FleetService;
import tqs.ua.pedalpoint.backend.fleet.RegisterBikeRequest;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.payment.ChargeRepository;
import tqs.ua.pedalpoint.backend.telemetry.TelemetryHandler;
import tqs.ua.pedalpoint.backend.telemetry.TelemetryMessage;
import tqs.ua.pedalpoint.backend.ticket.OpenTicketRequest;
import tqs.ua.pedalpoint.backend.ticket.TicketDto;
import tqs.ua.pedalpoint.backend.ticket.TicketRepository;
import tqs.ua.pedalpoint.backend.ticket.TicketService;
import tqs.ua.pedalpoint.backend.ticket.TicketSeverity;
import tqs.ua.pedalpoint.backend.ticket.TicketType;
import tqs.ua.pedalpoint.backend.trip.TripDto;
import tqs.ua.pedalpoint.backend.trip.TripRepository;
import tqs.ua.pedalpoint.backend.trip.TripService;
import tqs.ua.pedalpoint.backend.user.AppUser;
import tqs.ua.pedalpoint.backend.user.AppUserRepository;
import tqs.ua.pedalpoint.backend.user.Role;
import tqs.ua.pedalpoint.backend.user.UserProfile;

/**
 * Integration test (PDP-459): the V12 migration and the history written by the real services in their own
 * transactions, on PostgreSQL (Testcontainers). The changes of managed e-bikes are only flushed, never saved
 * explicitly, so this checks that the cascade really persists them, with the time of the application clock.
 * The clock of this context is set by the tests, so this class gets its own context and database.
 */
@Import({ TestcontainersConfiguration.class, BikeStateChangeIT.SetClock.class })
@SpringBootTest
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class BikeStateChangeIT {

    private static final String PREFIX = "SC-";
    private static final String USER = "sc-user@ua.pt";
    private static final String TECHNICIAN = "sc-technician@ua.pt";
    private static final Instant T0 = Instant.parse("2026-12-12T09:00:00Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class SetClock {
        @Bean
        @Primary
        ScenarioClock testClock() {
            return new ScenarioClock();
        }
    }

    private final ScenarioClock clock;
    private final BikeRepository bikeRepository;
    private final BikeStateChangeRepository changeRepository;
    private final HubRepository hubRepository;
    private final BookingService bookingService;
    private final BookingRepository bookingRepository;
    private final TripService tripService;
    private final TripRepository tripRepository;
    private final ChargeRepository chargeRepository;
    private final TicketService ticketService;
    private final TicketRepository ticketRepository;
    private final FleetService fleetService;
    private final TelemetryHandler telemetry;
    private final AppUserRepository userRepository;
    private final EntityManagerFactory entityManagerFactory;
    private final TransactionTemplate transactions;

    private Hub hub;

    BikeStateChangeIT(ScenarioClock clock, BikeRepository bikeRepository, BikeStateChangeRepository changeRepository,
            HubRepository hubRepository, BookingService bookingService, BookingRepository bookingRepository,
            TripService tripService, TripRepository tripRepository, ChargeRepository chargeRepository,
            TicketService ticketService, TicketRepository ticketRepository, FleetService fleetService,
            TelemetryHandler telemetry, AppUserRepository userRepository, EntityManagerFactory entityManagerFactory,
            PlatformTransactionManager transactionManager) {
        this.clock = clock;
        this.bikeRepository = bikeRepository;
        this.changeRepository = changeRepository;
        this.hubRepository = hubRepository;
        this.bookingService = bookingService;
        this.bookingRepository = bookingRepository;
        this.tripService = tripService;
        this.tripRepository = tripRepository;
        this.chargeRepository = chargeRepository;
        this.ticketService = ticketService;
        this.ticketRepository = ticketRepository;
        this.fleetService = fleetService;
        this.telemetry = telemetry;
        this.userRepository = userRepository;
        this.entityManagerFactory = entityManagerFactory;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @BeforeEach
    void setUp() {
        clock.set(T0);
        hub = hubRepository.save(new Hub("State IT hub", 10, 41.5, -8.5));
    }

    @AfterEach
    void cleanUp() {
        clock.reset();
        chargeRepository.deleteAll();
        tripRepository.deleteAll();
        bookingRepository.deleteAll();
        ticketRepository.deleteAll();
        // the history of these e-bikes goes with them (ON DELETE CASCADE)
        bikeRepository.findAll().stream().filter(bike -> bike.getCode().startsWith(PREFIX))
                .forEach(bikeRepository::delete);
        hubRepository.delete(hub);
        userRepository.findAll().stream().filter(user -> user.getEmail().startsWith("sc-"))
                .forEach(userRepository::delete);
    }

    @Requirement("PDP-459")
    @Test
    void theMigrationRecordsTheStateOfEachExistingEBikeOnceAsStartingPoint() {
        // the e-bikes of V5, in the state they had when V12 ran
        assertThat(history("PP-E003")).extracting(BikeStateChange::getOldState, BikeStateChange::getNewState)
                .containsExactly(tuple(null, BikeState.CHARGING));
        assertThat(history("PP-E005")).extracting(BikeStateChange::getOldState, BikeStateChange::getNewState)
                .containsExactly(tuple(null, BikeState.MAINTENANCE));
        assertThat(history("PP-E001")).singleElement()
                .satisfies(change -> assertThat(change.getChangedAt()).isNotNull());
    }

    @Requirement("PDP-459")
    @Test
    void bookingTripAndTelemetryChangesAreRecordedWithTheTimeOfTheChange() {
        Bike bike = bikeRepository.save(new Bike(PREFIX + "001", BikeType.E_BIKE, BikeState.AVAILABLE, 80, hub));

        // a booking that starts in 5 minutes gets the e-bike right away, then is cancelled
        BookingDto booking = bookingService.create(USER, new CreateBookingRequest(hub.getId(), BikeType.E_BIKE,
                T0.plus(Duration.ofMinutes(5)), T0.plus(Duration.ofMinutes(65))));
        at(1);
        bookingService.cancel(USER, booking.id());
        at(2);
        TripDto trip = tripService.start(USER, bike.getCode());
        at(3);
        // in use with a low battery: no change until the trip ends
        telemetry.onTelemetry(new TelemetryMessage(bike.getCode(), 10, hub.getName(), Bike.LOCKED, null));
        at(4);
        tripService.end(USER, trip.id());
        at(5);
        telemetry.onTelemetry(new TelemetryMessage(bike.getCode(), 20, hub.getName(), Bike.LOCKED, null));
        at(6);
        telemetry.onTelemetry(new TelemetryMessage(bike.getCode(), 21, hub.getName(), Bike.LOCKED, null));

        assertThat(history(bike.getCode()))
                .extracting(BikeStateChange::getOldState, BikeStateChange::getNewState, BikeStateChange::getChangedAt)
                .containsExactly(
                        tuple(null, BikeState.AVAILABLE, T0),
                        tuple(BikeState.AVAILABLE, BikeState.RESERVED, T0),
                        tuple(BikeState.RESERVED, BikeState.AVAILABLE, minutes(1)),
                        tuple(BikeState.AVAILABLE, BikeState.IN_USE, minutes(2)),
                        tuple(BikeState.IN_USE, BikeState.CHARGING, minutes(4)),
                        tuple(BikeState.CHARGING, BikeState.AVAILABLE, minutes(5)));
    }

    @Requirement("PDP-459")
    @Test
    void operatorAndTicketChangesAreRecordedAndReactivatingWithAnOpenTicketIsOneChange() {
        userRepository.save(new AppUser(TECHNICIAN, "not-used", Role.TECHNICIAN, UserProfile.STAFF));
        FleetBikeDto bike = fleetService.register(new RegisterBikeRequest(PREFIX + "002", BikeType.E_BIKE, hub.getId(), 80));
        at(1);
        TicketDto ticket = ticketService.open(
                new OpenTicketRequest(bike.code(), TicketType.REPAIR, TicketSeverity.NORMAL, null));
        at(2);
        fleetService.retire(bike.id());
        at(3);
        fleetService.reactivate(bike.id());
        at(4);
        ticketService.assign(ticket.id(), TECHNICIAN);
        ticketService.close(ticket.id(), TECHNICIAN);

        assertThat(history(bike.code()))
                .extracting(BikeStateChange::getOldState, BikeStateChange::getNewState, BikeStateChange::getChangedAt)
                .containsExactly(
                        tuple(null, BikeState.AVAILABLE, T0),
                        tuple(BikeState.AVAILABLE, BikeState.MAINTENANCE, minutes(1)),
                        tuple(BikeState.MAINTENANCE, BikeState.RETIRED, minutes(2)),
                        tuple(BikeState.RETIRED, BikeState.MAINTENANCE, minutes(3)),
                        tuple(BikeState.MAINTENANCE, BikeState.AVAILABLE, minutes(4)));
    }

    @Requirement("PDP-459")
    @Test
    void recordingAChangeDoesNotLoadTheHistoryOfTheEBike() {
        String code = bikeRepository.save(new Bike(PREFIX + "003", BikeType.E_BIKE, BikeState.AVAILABLE, 80, hub))
                .getCode();

        // telemetry arrives every minute for every e-bike: a change must not read the whole history
        Boolean historyLoaded = transactions.execute(status -> {
            Bike bike = bikeRepository.findByCode(code).orElseThrow();
            bike.recordTelemetry(10, hubRepository.findById(hub.getId()).orElseThrow(), Bike.LOCKED, T0, 20);
            bikeRepository.flush();
            return entityManagerFactory.getPersistenceUnitUtil().isLoaded(bike, "stateChanges");
        });

        assertThat(historyLoaded).isFalse();
        assertThat(history(code)).extracting(BikeStateChange::getNewState)
                .containsExactly(BikeState.AVAILABLE, BikeState.CHARGING);
    }

    private List<BikeStateChange> history(String code) {
        Long id = bikeRepository.findByCode(code).orElseThrow().getId();
        return changeRepository.findByBikeIdOrderByChangedAtAscIdAsc(id);
    }

    private void at(int minutes) {
        clock.set(minutes(minutes));
    }

    private static Instant minutes(int minutes) {
        return T0.plus(Duration.ofMinutes(minutes));
    }
}
