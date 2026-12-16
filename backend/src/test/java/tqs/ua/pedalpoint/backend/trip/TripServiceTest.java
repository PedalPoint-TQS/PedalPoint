package tqs.ua.pedalpoint.backend.trip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeType;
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

@ExtendWith(MockitoExtension.class)
class TripServiceTest {

    private static final String TIAGO = "tiago@ua.pt";
    private static final String BEATRIZ = "beatriz@ua.pt";
    private static final Instant NOW = Instant.parse("2026-12-07T09:00:00Z");
    private static final int MIN_BATTERY = 20;
    private static final HeldDeposit HELD = new HeldDeposit(TIAGO, new BigDecimal("20.00"), "sim_1", NOW);

    @Mock
    private TripRepository tripRepository;
    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private BikeRepository bikeRepository;
    @Mock
    private HubRepository hubRepository;
    @Mock
    private ChargeService chargeService;
    @Mock
    private UsageRulesService usageRules;

    private TripService service;

    private final FakeTransactionManager transactions = new FakeTransactionManager();

    private final Hub residencias = hub(1L, "Residências", 10, 40.6280, -8.6550);
    private final Hub biblioteca = hub(2L, "Biblioteca", 8, 40.6320, -8.6595);
    private final Hub fisica = hub(3L, "Física", 2, 40.6330, -8.6600);

    @BeforeEach
    void setUp() {
        service = new TripService(tripRepository, bookingRepository, bikeRepository, hubRepository, usageRules,
                chargeService, Clock.fixed(NOW, ZoneOffset.UTC), transactions);
        lenient().when(chargeService.holdDeposit(anyString(), anyString())).thenReturn(Optional.of(HELD));
        lenient().when(chargeService.overtimeOf(any(Duration.class)))
                .thenReturn(new Overtime(0, new BigDecimal("0.00")));
        lenient().when(usageRules.current()).thenReturn(new UsageRuleValues(120, 7, 10, MIN_BATTERY, 1));
        lenient().when(usageRules.minBatteryToUse()).thenReturn(MIN_BATTERY);
        lenient().when(tripRepository.save(any(Trip.class))).thenAnswer(call -> call.getArgument(0));
    }

    // --- US-06: unlock ---

    @Requirement("PDP-38")
    @Test
    void unlockingAnAvailableBikeStartsATripAtItsHub() {
        Bike bike = parked("EB-001", BikeState.AVAILABLE, 80, residencias);

        TripDto trip = service.start(TIAGO, "EB-001");

        assertThat(trip.startHub()).isEqualTo("Residências");
        assertThat(trip.startedAt()).isEqualTo(NOW);
        assertThat(trip.status()).isEqualTo(TripStatus.ACTIVE);
        assertThat(bike.getState()).isEqualTo(BikeState.IN_USE);
        assertThat(bike.getHub()).isNull();
    }

    @Requirement("PDP-38")
    @Test
    void anAvailableBikeExactlyAtTheMinimumBatteryCanBeUnlocked() {
        parked("EB-001", BikeState.AVAILABLE, MIN_BATTERY, residencias);

        assertThat(service.start(TIAGO, "EB-001").status()).isEqualTo(TripStatus.ACTIVE);
    }

    @Requirement("PDP-38")
    @ParameterizedTest
    @CsvSource({
            "CHARGING, 15, This e-bike is charging",
            "AVAILABLE, 19, This e-bike is charging",
            "RESERVED, 80, This e-bike is reserved",
            "MAINTENANCE, 90, This e-bike is not available",
            "RETIRED, 90, This e-bike is not available",
    })
    void onlyAnAvailableBikeCanBeUnlocked(BikeState state, int battery, String message) {
        Bike bike = parked("EB-001", state, battery, residencias);

        assertThatThrownBy(() -> service.start(TIAGO, "EB-001"))
                .isInstanceOf(TripRejectedException.class).hasMessage(message);
        assertThat(bike.getState()).isEqualTo(state);
        verify(tripRepository, never()).save(any());
    }

    @Requirement("PDP-38")
    @Test
    void aBikeInUseCannotBeUnlocked() {
        Bike bike = parked("EB-001", BikeState.AVAILABLE, 80, residencias);
        bike.startTrip();

        assertThatThrownBy(() -> service.start(TIAGO, "EB-001")).hasMessage("This e-bike is not available");
    }

    @Requirement("PDP-38")
    @Test
    void aUserWithAnActiveTripCannotUnlockAnotherBike() {
        Bike bike = parked("EB-002", BikeState.AVAILABLE, 80, residencias);
        when(tripRepository.countByUserEmailAndStatus(TIAGO, TripStatus.ACTIVE)).thenReturn(1L);

        assertThatThrownBy(() -> service.start(TIAGO, "EB-002"))
                .isInstanceOf(TripRejectedException.class)
                .hasMessage("You already have an active booking or trip");
        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
    }

    @Requirement("PDP-38")
    @Test
    void theLimitOfActiveTripsComesFromTheUsageRules() {
        parked("EB-002", BikeState.AVAILABLE, 80, residencias);
        when(usageRules.current()).thenReturn(new UsageRuleValues(120, 7, 10, MIN_BATTERY, 2));
        when(tripRepository.countByUserEmailAndStatus(TIAGO, TripStatus.ACTIVE)).thenReturn(1L);

        assertThat(service.start(TIAGO, "EB-002").status()).isEqualTo(TripStatus.ACTIVE);
    }

    // --- US-05/US-06: unlock with a booking ---

    @Requirement("PDP-41")
    @Test
    void unlockingTheBikeAssignedToMyBookingPicksTheBookingUp() {
        Bike bike = parked("EB-001", BikeState.AVAILABLE, 80, residencias);
        ReflectionTestUtils.setField(bike, "id", 11L);
        Booking booking = new Booking(TIAGO, residencias, BikeType.E_BIKE, NOW.plusSeconds(300), NOW.plusSeconds(3900),
                NOW.minusSeconds(3600), 10);
        booking.assign(bike);
        when(bookingRepository.findByUserEmailAndStatusAndAssignedBikeId(TIAGO, BookingStatus.CONFIRMED, 11L))
                .thenReturn(Optional.of(booking));

        TripDto trip = service.start(TIAGO, "EB-001");

        assertThat(trip.status()).isEqualTo(TripStatus.ACTIVE);
        assertThat(trip.startHub()).isEqualTo("Residências");
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.PICKED_UP);
        assertThat(bike.getState()).isEqualTo(BikeState.IN_USE);
    }

    @Requirement("PDP-41")
    @Test
    void aConfirmedBookingCountsAsAnActiveBookingOrTrip() {
        Bike bike = parked("EB-002", BikeState.AVAILABLE, 80, residencias);
        when(bookingRepository.countByUserEmailAndStatus(TIAGO, BookingStatus.CONFIRMED)).thenReturn(1L);

        assertThatThrownBy(() -> service.start(TIAGO, "EB-002"))
                .isInstanceOf(TripRejectedException.class)
                .hasMessage("You already have an active booking or trip");
        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
    }

    @Requirement("PDP-38")
    @Test
    void anUnknownBikeIsNotFound() {
        when(bikeRepository.findByCode("EB-999")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.start(TIAGO, "EB-999")).isInstanceOf(BikeNotFoundException.class);
    }

    // --- US-39: deposit ---

    @Requirement("PDP-63")
    @Test
    void unlockingHoldsTheDepositAndRecordsItWithTheTrip() {
        parked("EB-001", BikeState.AVAILABLE, 80, residencias);
        when(tripRepository.save(any(Trip.class))).thenAnswer(call -> {
            Trip trip = call.getArgument(0);
            ReflectionTestUtils.setField(trip, "id", 10L);
            return trip;
        });

        service.start(TIAGO, "EB-001");

        verify(chargeService).holdDeposit(TIAGO, "EB-001");
        verify(chargeService).recordDeposit(10L, HELD);
        verify(chargeService, never()).cancelDeposit(any());
    }

    @Requirement("PDP-63")
    @Test
    void aRefusedDepositRejectsTheUnlockAndStartsNoTrip() {
        Bike bike = parked("EB-001", BikeState.AVAILABLE, 80, residencias);
        when(chargeService.holdDeposit(TIAGO, "EB-001")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.start(TIAGO, "EB-001"))
                .isInstanceOf(TripRejectedException.class).hasMessage("The deposit could not be held");
        verify(tripRepository, never()).save(any());
        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
    }

    @Requirement("PDP-470")
    @Test
    void noDepositIsHeldForAnUnlockThatIsRejected() {
        parked("EB-001", BikeState.CHARGING, 10, residencias);

        assertThatThrownBy(() -> service.start(TIAGO, "EB-001")).isInstanceOf(TripRejectedException.class);
        verify(chargeService, never()).holdDeposit(anyString(), anyString());
    }

    @Requirement("PDP-470")
    @Test
    void theDepositIsHeldBetweenTheCheckAndTheTransactionThatStartsTheTrip() {
        parked("EB-001", BikeState.AVAILABLE, 80, residencias);
        List<Boolean> holdInTransaction = new ArrayList<>();
        List<Boolean> recordInTransaction = new ArrayList<>();
        when(chargeService.holdDeposit(TIAGO, "EB-001")).thenAnswer(call -> {
            holdInTransaction.add(FakeTransactionManager.inTransaction());
            return Optional.of(HELD);
        });
        doAnswer(call -> recordInTransaction.add(FakeTransactionManager.inTransaction()))
                .when(chargeService).recordDeposit(any(), any());

        service.start(TIAGO, "EB-001");

        assertThat(holdInTransaction).containsExactly(false);
        assertThat(recordInTransaction).containsExactly(true);
        assertThat(transactions.outcomes()).as("the read-only check, then the unlock").containsExactly("commit",
                "commit");
    }

    @Requirement("PDP-470")
    @Test
    void theDepositIsGivenBackWhenTheEBikeIsTakenAfterItWasHeld() {
        Bike bike = parked("EB-001", BikeState.AVAILABLE, 80, residencias);
        // another user unlocks it while the gateway holds the deposit
        when(chargeService.holdDeposit(TIAGO, "EB-001")).thenAnswer(call -> {
            bike.startTrip();
            return Optional.of(HELD);
        });
        List<Boolean> cancelInTransaction = new ArrayList<>();
        doAnswer(call -> cancelInTransaction.add(FakeTransactionManager.inTransaction()))
                .when(chargeService).cancelDeposit(HELD);

        assertThatThrownBy(() -> service.start(TIAGO, "EB-001"))
                .isInstanceOf(TripRejectedException.class).hasMessage("This e-bike is not available");
        verify(chargeService).cancelDeposit(HELD);
        assertThat(cancelInTransaction).containsExactly(false);
        verify(chargeService, never()).recordDeposit(any(), any());
        assertThat(transactions.outcomes()).containsExactly("commit", "rollback");
    }

    @Requirement("PDP-470")
    @Test
    void theDepositIsGivenBackWhenTheEBikeChangedAtTheSameTime() {
        parked("EB-001", BikeState.AVAILABLE, 80, residencias);
        when(tripRepository.save(any(Trip.class)))
                .thenThrow(new ObjectOptimisticLockingFailureException(Bike.class, 1L));

        assertThatThrownBy(() -> service.start(TIAGO, "EB-001"))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
        verify(chargeService).cancelDeposit(HELD);
    }

    // --- US-12: overtime ---

    @Requirement("PDP-63")
    @Test
    void endingATripRecordsTheOvertimeOfItsDurationAndSettlesIt() {
        Trip trip = activeTrip(10L, TIAGO, 60);
        lockedAt(trip, biblioteca);
        Overtime overtime = new Overtime(3, new BigDecimal("0.30"));
        when(chargeService.overtimeOf(Duration.ofMinutes(10))).thenReturn(overtime);

        TripDto ended = service.end(TIAGO, 10L);

        assertThat(ended.overtimeMinutes()).isEqualTo(3);
        assertThat(ended.overtimeCost()).isEqualByComparingTo("0.30");
        verify(chargeService).settle(TIAGO, 10L, overtime);
    }

    @Requirement("PDP-63")
    @Test
    void aTripThatDoesNotEndIsNotSettled() {
        Trip trip = activeTrip(10L, TIAGO, 60);
        trip.getBike().recordTelemetry(60, null, "UNLOCKED", NOW, MIN_BATTERY);

        assertThatThrownBy(() -> service.end(TIAGO, 10L)).isInstanceOf(TripRejectedException.class);
        verify(chargeService, never()).settle(anyString(), anyLong(), any(Overtime.class));
        assertThat(transactions.outcomes()).containsExactly("rollback");
    }

    @Requirement("PDP-470")
    @Test
    void theTripIsEndedWithItsRowLockedAndSettledAfterTheCommit() {
        Trip trip = activeTrip(10L, TIAGO, 60);
        lockedAt(trip, biblioteca);
        List<Boolean> settleInTransaction = new ArrayList<>();
        doAnswer(call -> settleInTransaction.add(FakeTransactionManager.inTransaction()))
                .when(chargeService).settle(anyString(), anyLong(), any(Overtime.class));

        service.end(TIAGO, 10L);

        verify(tripRepository).findByIdForUpdate(10L);
        verify(tripRepository, never()).findById(anyLong());
        assertThat(transactions.outcomes()).containsExactly("commit");
        assertThat(settleInTransaction).containsExactly(false);
    }

    @Requirement("PDP-470")
    @Test
    void aTripEndedTwiceIsSettledOnce() {
        Trip trip = activeTrip(10L, TIAGO, 60);
        lockedAt(trip, biblioteca);
        service.end(TIAGO, 10L);

        assertThatThrownBy(() -> service.end(TIAGO, 10L)).isInstanceOf(TripRejectedException.class);
        verify(chargeService).settle(anyString(), anyLong(), any(Overtime.class));
        InOrder order = inOrder(tripRepository, chargeService);
        order.verify(tripRepository).findByIdForUpdate(10L);
        order.verify(chargeService).settle(anyString(), anyLong(), any(Overtime.class));
        order.verify(tripRepository).findByIdForUpdate(10L);
    }

    // --- US-07: end ---

    @Requirement("PDP-38")
    @Test
    void theTripEndsAtTheHubWhereTheBikeIsLocked() {
        Trip trip = activeTrip(10L, TIAGO, 60);
        lockedAt(trip, biblioteca);

        TripDto ended = service.end(TIAGO, 10L);

        assertThat(ended.endHub()).isEqualTo("Biblioteca");
        assertThat(ended.endedAt()).isEqualTo(NOW);
        assertThat(ended.status()).isEqualTo(TripStatus.ENDED);
        assertThat(trip.getBike().getState()).isEqualTo(BikeState.AVAILABLE);
        assertThat(trip.getBike().getHub()).isSameAs(biblioteca);
    }

    @Requirement("PDP-38")
    @ParameterizedTest
    @CsvSource({ "20, AVAILABLE", "19, CHARGING" })
    void belowTheMinimumBatteryTheBikeIsChargingAtTheEnd(int battery, BikeState state) {
        Trip trip = activeTrip(10L, TIAGO, battery);
        lockedAt(trip, biblioteca);

        service.end(TIAGO, 10L);

        assertThat(trip.getBike().getState()).isEqualTo(state);
    }

    @Requirement("PDP-38")
    @Test
    void theTripDoesNotEndWhenTheBikeIsNotLocked() {
        Trip trip = activeTrip(10L, TIAGO, 60);
        trip.getBike().recordTelemetry(60, biblioteca, "UNLOCKED", NOW, MIN_BATTERY);

        assertThatThrownBy(() -> service.end(TIAGO, 10L))
                .isInstanceOf(TripRejectedException.class)
                .hasMessage("Lock the e-bike at a hub to end the trip");
        assertThat(trip.isActive()).isTrue();
        assertThat(trip.getBike().getState()).isEqualTo(BikeState.IN_USE);
    }

    @Requirement("PDP-38")
    @Test
    void theTripDoesNotEndOutsideAHub() {
        Trip trip = activeTrip(10L, TIAGO, 60);
        trip.getBike().recordTelemetry(60, null, "LOCKED", NOW, MIN_BATTERY);

        assertThatThrownBy(() -> service.end(TIAGO, 10L)).hasMessage("Lock the e-bike at a hub to end the trip");
        assertThat(trip.isActive()).isTrue();
    }

    @Requirement("PDP-38")
    @Test
    void theTripDoesNotEndWithoutTelemetryAfterTheUnlock() {
        activeTrip(10L, TIAGO, 60);

        assertThatThrownBy(() -> service.end(TIAGO, 10L)).hasMessage("Lock the e-bike at a hub to end the trip");
    }

    @Requirement("PDP-38")
    @Test
    void aFullHubSuggestsTheNearestHubWithFreeDocks() {
        Trip trip = activeTrip(10L, TIAGO, 60);
        lockedAt(trip, fisica);
        docksInUse(fisica, 2);
        when(hubRepository.findAll()).thenReturn(List.of(residencias, biblioteca, fisica));

        assertThatThrownBy(() -> service.end(TIAGO, 10L))
                .isInstanceOfSatisfying(HubFullException.class, e -> {
                    assertThat(e).hasMessage("This hub is full");
                    assertThat(e.getSuggestedHub()).isEqualTo("Biblioteca");
                });
        assertThat(trip.isActive()).isTrue();
        assertThat(trip.getBike().getState()).isEqualTo(BikeState.IN_USE);
    }

    @Requirement("PDP-38")
    @Test
    void aNearerHubThatIsAlsoFullIsNotSuggested() {
        Trip trip = activeTrip(10L, TIAGO, 60);
        lockedAt(trip, fisica);
        docksInUse(fisica, 2);
        docksInUse(biblioteca, 8);
        when(hubRepository.findAll()).thenReturn(List.of(residencias, biblioteca, fisica));

        assertThatThrownBy(() -> service.end(TIAGO, 10L))
                .isInstanceOfSatisfying(HubFullException.class,
                        e -> assertThat(e.getSuggestedHub()).isEqualTo("Residências"));
    }

    @Requirement("PDP-38")
    @Test
    void hubsWithoutALocationAreNeverSuggested() {
        Trip trip = activeTrip(10L, TIAGO, 60);
        lockedAt(trip, fisica);
        docksInUse(fisica, 2);
        when(hubRepository.findAll()).thenReturn(List.of(fisica, hub(4L, "Sem local", 10, null, null)));

        assertThatThrownBy(() -> service.end(TIAGO, 10L))
                .isInstanceOfSatisfying(HubFullException.class, e -> assertThat(e.getSuggestedHub()).isNull());
    }

    @Requirement("PDP-38")
    @Test
    void aHubWithOneFreeDockAcceptsTheBike() {
        Trip trip = activeTrip(10L, TIAGO, 60);
        lockedAt(trip, fisica);
        docksInUse(fisica, 1);

        assertThat(service.end(TIAGO, 10L).endHub()).isEqualTo("Física");
    }

    @Requirement("PDP-38")
    @Test
    void retiredBikesDoNotTakeADock() {
        Trip trip = activeTrip(10L, TIAGO, 60);
        lockedAt(trip, fisica);

        service.end(TIAGO, 10L);

        // the count that decides whether the hub is full leaves RETIRED e-bikes out
        verify(bikeRepository).countByHubIdAndStateNot(fisica.getId(), BikeState.RETIRED);
    }

    @Requirement("PDP-38")
    @Test
    void aUserCannotEndTheTripOfAnotherUser() {
        Trip trip = activeTrip(10L, BEATRIZ, 60);
        lockedAt(trip, biblioteca);

        assertThatThrownBy(() -> service.end(TIAGO, 10L)).isInstanceOf(NotYourTripException.class);
        assertThat(trip.isActive()).isTrue();
    }

    @Requirement("PDP-38")
    @Test
    void anEndedTripCannotEndAgain() {
        Trip trip = activeTrip(10L, TIAGO, 60);
        lockedAt(trip, biblioteca);
        service.end(TIAGO, 10L);

        assertThatThrownBy(() -> service.end(TIAGO, 10L))
                .isInstanceOf(TripRejectedException.class).hasMessage("This trip has already ended");
    }

    @Requirement("PDP-38")
    @Test
    void anUnknownTripIsNotFound() {
        when(tripRepository.findByIdForUpdate(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.end(TIAGO, 99L)).isInstanceOf(TripNotFoundException.class);
    }

    // --- PDP-48: my trips ---

    @Requirement("PDP-48")
    @Test
    void myTripsListTheActiveTripFirstThenTheMostRecentlyEnded() {
        Trip endedFirst = trip(1L, "EB-001", NOW.minusSeconds(7200), NOW.minusSeconds(6000));
        Trip active = trip(2L, "EB-002", NOW.minusSeconds(600), null);
        Trip endedLast = trip(3L, "EB-003", NOW.minusSeconds(4000), NOW.minusSeconds(3000));
        when(tripRepository.findByUserEmail(TIAGO)).thenReturn(List.of(endedFirst, active, endedLast));

        List<TripDto> trips = service.findMine(TIAGO);

        assertThat(trips).extracting(TripDto::id).containsExactly(2L, 3L, 1L);
        assertThat(trips.get(0).status()).isEqualTo(TripStatus.ACTIVE);
        assertThat(trips.get(0).endHub()).isNull();
        assertThat(trips.get(1).endHub()).isEqualTo("Biblioteca");
        assertThat(trips.get(1).endedAt()).isEqualTo(NOW.minusSeconds(3000));
    }

    // --- helpers ---

    /** A trip of TIAGO from Residências; ended at Biblioteca when {@code endedAt} is not null. */
    private Trip trip(Long id, String code, Instant startedAt, Instant endedAt) {
        Bike bike = new Bike(code, BikeType.E_BIKE, BikeState.AVAILABLE, 80, residencias);
        Trip trip = new Trip(TIAGO, bike, residencias, startedAt);
        if (endedAt != null) {
            trip.end(biblioteca, endedAt);
        }
        ReflectionTestUtils.setField(trip, "id", id);
        return trip;
    }

    private Bike parked(String code, BikeState state, int battery, Hub hub) {
        Bike bike = new Bike(code, BikeType.E_BIKE, state, battery, hub);
        lenient().when(bikeRepository.findByCode(code)).thenReturn(Optional.of(bike));
        return bike;
    }

    private Trip activeTrip(Long id, String email, int battery) {
        Bike bike = new Bike("EB-001", BikeType.E_BIKE, BikeState.AVAILABLE, battery, residencias);
        bike.startTrip();
        Trip trip = new Trip(email, bike, residencias, NOW.minusSeconds(600));
        ReflectionTestUtils.setField(trip, "id", id);
        lenient().when(tripRepository.findByIdForUpdate(id)).thenReturn(Optional.of(trip));
        return trip;
    }

    /** Parked e-bikes that are not RETIRED; hubs not set up here have none. */
    private void docksInUse(Hub hub, long count) {
        lenient().when(bikeRepository.countByHubIdAndStateNot(hub.getId(), BikeState.RETIRED)).thenReturn(count);
    }

    private static void lockedAt(Trip trip, Hub hub) {
        trip.getBike().recordTelemetry(trip.getBike().getBatteryLevel(), hub, "LOCKED", NOW, MIN_BATTERY);
    }

    private static Hub hub(Long id, String name, int capacity, Double latitude, Double longitude) {
        Hub hub = new Hub(name, capacity, latitude, longitude);
        ReflectionTestUtils.setField(hub, "id", id);
        return hub;
    }
}
