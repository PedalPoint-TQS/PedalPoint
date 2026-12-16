package tqs.ua.pedalpoint.backend.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeType;
import tqs.ua.pedalpoint.backend.bike.HubNotFoundException;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.rules.UsageRuleValues;
import tqs.ua.pedalpoint.backend.rules.UsageRulesService;
import tqs.ua.pedalpoint.backend.trip.TripRepository;
import tqs.ua.pedalpoint.backend.trip.TripStatus;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    private static final String TIAGO = "tiago@ua.pt";
    private static final Instant NOW = Instant.parse("2026-12-07T09:00:00Z");
    private static final int MIN_BATTERY = 20;
    private static final int CHARGE_PER_MINUTE = 1;

    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private BikeRepository bikeRepository;
    @Mock
    private HubRepository hubRepository;
    @Mock
    private TripRepository tripRepository;
    @Mock
    private UsageRulesService usageRules;

    private BookingService service;

    private final Hub biblioteca = hub(2L, "Biblioteca");

    @BeforeEach
    void setUp() {
        service = new BookingService(bookingRepository, bikeRepository, hubRepository, tripRepository, usageRules,
                Clock.fixed(NOW, ZoneOffset.UTC), CHARGE_PER_MINUTE);
        lenient().when(usageRules.current()).thenReturn(new UsageRuleValues(120, 7, 10, MIN_BATTERY, 1));
        lenient().when(hubRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(biblioteca));
        lenient().when(bookingRepository.save(any(Booking.class))).thenAnswer(call -> call.getArgument(0));
    }

    // --- create: the period (R4) ---

    @Requirement("PDP-41")
    @ParameterizedTest
    @CsvSource({
            "08:30, 09:30, The booking must start in the future",
            "09:00, 09:30, The booking must start in the future",
            "11:00, 10:00, The booking must end after it starts",
            "10:00, 10:00, The booking must end after it starts",
            "10:00, 12:01, A booking cannot be longer than 2 hours",
    })
    void anInvalidPeriodIsRejected(String start, String end, String message) {
        assertThatThrownBy(() -> service.create(TIAGO, request(at(start), at(end))))
                .isInstanceOf(InvalidBookingPeriodException.class).hasMessage(message);
        verify(bookingRepository, never()).save(any());
    }

    @Requirement("PDP-41")
    @Test
    void aBookingCanStartExactlySevenDaysAheadButNotLater() {
        bikes(bike("EB-001", BikeState.AVAILABLE, 80));
        Instant sevenDaysAhead = NOW.plusSeconds(7 * 24 * 3600);

        assertThat(service.create(TIAGO, request(sevenDaysAhead, sevenDaysAhead.plusSeconds(3600))).status())
                .isEqualTo(BookingStatus.CONFIRMED);
        assertThatThrownBy(() -> service.create(TIAGO,
                request(sevenDaysAhead.plusSeconds(60), sevenDaysAhead.plusSeconds(3660))))
                .hasMessage("Bookings can be made up to 7 days ahead");
    }

    @Requirement("PDP-41")
    @Test
    void aBookingCanLastExactlyTheMaximumTripDuration() {
        bikes(bike("EB-001", BikeState.AVAILABLE, 80));

        assertThat(service.create(TIAGO, request(at("10:00"), at("12:00"))).status())
                .isEqualTo(BookingStatus.CONFIRMED);
    }

    @Requirement("PDP-41")
    @Test
    void theLimitsComeFromTheUsageRulesInForce() {
        when(usageRules.current()).thenReturn(new UsageRuleValues(90, 1, 10, MIN_BATTERY, 1));

        assertThatThrownBy(() -> service.create(TIAGO, request(at("10:00"), at("11:31"))))
                .hasMessage("A booking cannot be longer than 90 minutes");
        assertThatThrownBy(() -> service.create(TIAGO,
                request(NOW.plusSeconds(24 * 3600 + 60), NOW.plusSeconds(24 * 3600 + 3660))))
                .hasMessage("Bookings can be made up to 1 day ahead");
    }

    @Requirement("PDP-39")
    @Test
    void aNewBookingKeepsTheGracePeriodOfTheRulesInForce() {
        when(usageRules.current()).thenReturn(new UsageRuleValues(120, 7, 5, MIN_BATTERY, 1));
        bikes(bike("EB-001", BikeState.AVAILABLE, 80));

        service.create(TIAGO, request(at("10:00"), at("11:00")));

        ArgumentCaptor<Booking> saved = ArgumentCaptor.forClass(Booking.class);
        verify(bookingRepository).save(saved.capture());
        assertThat(saved.getValue().getGraceMinutes()).isEqualTo(5);
        assertThat(saved.getValue().pickUpDeadline()).isEqualTo(at("10:05"));
    }

    // --- create: one active booking or trip (R7) ---

    @Requirement("PDP-41")
    @Test
    void aUserWithAConfirmedBookingCannotBookAgain() {
        when(bookingRepository.countByUserEmailAndStatus(TIAGO, BookingStatus.CONFIRMED)).thenReturn(1L);

        assertThatThrownBy(() -> service.create(TIAGO, request(at("10:00"), at("11:00"))))
                .isInstanceOf(BookingRejectedException.class)
                .hasMessage("You already have an active booking or trip");
    }

    @Requirement("PDP-41")
    @Test
    void aUserWithAnActiveTripCannotBook() {
        when(tripRepository.countByUserEmailAndStatus(TIAGO, TripStatus.ACTIVE)).thenReturn(1L);

        assertThatThrownBy(() -> service.create(TIAGO, request(at("10:00"), at("11:00"))))
                .hasMessage("You already have an active booking or trip");
    }

    // --- create: enough e-bikes for the overlapping bookings (R5) ---

    @Requirement("PDP-41")
    @Test
    void aBookingIsAcceptedWhileThereAreMoreUsableBikesThanOverlappingBookings() {
        bikes(bike("EB-001", BikeState.AVAILABLE, 80), bike("EB-002", BikeState.AVAILABLE, 80));
        overlapping(1);

        BookingDto booking = service.create(TIAGO, request(at("10:00"), at("11:00")));

        assertThat(booking.status()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(booking.assignedBike()).isNull();
    }

    @Requirement("PDP-41")
    @Test
    void aBookingIsRejectedWhenTheOverlappingBookingsTakeAllTheBikes() {
        bikes(bike("EB-001", BikeState.AVAILABLE, 80), bike("EB-002", BikeState.AVAILABLE, 80));
        overlapping(2);

        assertThatThrownBy(() -> service.create(TIAGO, request(at("10:45"), at("11:15"))))
                .isInstanceOf(BookingRejectedException.class)
                .hasMessage("No e-bikes of this type are free at this hub for this period");
    }

    @Requirement("PDP-41")
    @ParameterizedTest
    @CsvSource({ "5, true", "4, false" })
    void aChargingBikeCountsIfItReachesTheMinimumByTheStart(int battery, boolean accepted) {
        // 15 minutes until the start at 1% per minute: 5% + 15 = 20% (the minimum), 4% + 15 = 19%
        bikes(bike("EB-001", BikeState.CHARGING, battery));

        if (accepted) {
            assertThat(service.create(TIAGO, request(at("09:15"), at("10:00"))).status())
                    .isEqualTo(BookingStatus.CONFIRMED);
        } else {
            assertThatThrownBy(() -> service.create(TIAGO, request(at("09:15"), at("10:00"))))
                    .hasMessage("No e-bikes of this type are free at this hub for this period");
        }
    }

    @Requirement("PDP-41")
    @Test
    void theHubIsLockedBeforeCountingSoConcurrentBookingsAreMadeOneAtATime() {
        bikes(bike("EB-001", BikeState.AVAILABLE, 80));

        service.create(TIAGO, request(at("10:00"), at("11:00")));

        verify(hubRepository).findByIdForUpdate(2L);
        verify(hubRepository, never()).findById(any());
    }

    @Requirement("PDP-41")
    @Test
    void anUnknownHubIsNotFound() {
        when(hubRepository.findByIdForUpdate(99L)).thenReturn(Optional.empty());
        CreateBookingRequest request = new CreateBookingRequest(99L, BikeType.E_BIKE, at("10:00"), at("11:00"));

        assertThatThrownBy(() -> service.create(TIAGO, request)).isInstanceOf(HubNotFoundException.class);
    }

    @Requirement("PDP-41")
    @Test
    void aBookingStartingWithinTenMinutesGetsABikeRightAway() {
        Bike bike = bike("EB-001", BikeState.AVAILABLE, 80);
        bikes(bike);
        mostChargedAvailable(bike);

        BookingDto booking = service.create(TIAGO, request(at("09:05"), at("09:30")));

        assertThat(booking.assignedBike()).isEqualTo("EB-001");
        assertThat(bike.getState()).isEqualTo(BikeState.RESERVED);
    }

    // --- processDue: assignment 10 minutes before the start and expiry (R6) ---

    @Requirement("PDP-41")
    @Test
    void theMostChargedAvailableBikeIsAssignedAndReserved() {
        Booking booking = confirmed(at("09:10"));
        Bike bike = bike("EB-002", BikeState.AVAILABLE, 90);
        when(bookingRepository.findByStatusAndAssignedBikeIsNullAndStartAtLessThanEqual(BookingStatus.CONFIRMED,
                at("09:10"))).thenReturn(List.of(booking));
        mostChargedAvailable(bike);

        service.processDue();

        assertThat(booking.getAssignedBike()).isSameAs(bike);
        assertThat(bike.getState()).isEqualTo(BikeState.RESERVED);
    }

    @Requirement("PDP-41")
    @Test
    void aBookingStaysWithoutABikeWhileNoneIsAvailable() {
        Booking booking = confirmed(at("09:10"));
        when(bookingRepository.findByStatusAndAssignedBikeIsNullAndStartAtLessThanEqual(BookingStatus.CONFIRMED,
                at("09:10"))).thenReturn(List.of(booking));

        service.processDue();

        assertThat(booking.getAssignedBike()).isNull();
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Requirement("PDP-41")
    @Test
    void aBookingNotPickedUpWithinTheGracePeriodExpiresAndFreesItsBike() {
        // now 09:00, grace 10 minutes: a booking that started at 08:45 could be picked up until 08:55
        Booking booking = confirmed(at("08:45"));
        Bike bike = bike("EB-002", BikeState.AVAILABLE, 90);
        booking.assign(bike);
        when(bookingRepository.findByStatusAndStartAtBefore(BookingStatus.CONFIRMED, at("09:00")))
                .thenReturn(List.of(booking));

        service.processDue();

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
    }

    @Requirement("PDP-39")
    @Test
    void eachBookingExpiresAfterItsOwnGracePeriodNotTheOneInForce() {
        // now 09:00 and the rules in force say 10 minutes, but each booking keeps the grace it was created with
        Booking fiveMinutes = confirmed(at("08:54"), 5);
        Booking fifteenMinutes = confirmed(at("08:50"), 15);
        when(bookingRepository.findByStatusAndStartAtBefore(BookingStatus.CONFIRMED, at("09:00")))
                .thenReturn(List.of(fiveMinutes, fifteenMinutes));

        service.processDue();

        assertThat(fiveMinutes.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(fifteenMinutes.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Requirement("PDP-39")
    @Test
    void aBookingIsNotExpiredAtItsExactPickUpDeadline() {
        Booking booking = confirmed(at("08:50"), 10);
        when(bookingRepository.findByStatusAndStartAtBefore(BookingStatus.CONFIRMED, at("09:00")))
                .thenReturn(List.of(booking));

        service.processDue();

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(booking.pickUpDeadline()).isEqualTo(at("09:00"));
    }

    // --- cancel ---

    @Requirement("PDP-41")
    @Test
    void cancellingAConfirmedBookingFreesTheAssignedBike() {
        Booking booking = confirmed(at("10:00"));
        Bike bike = bike("EB-002", BikeState.AVAILABLE, 90);
        booking.assign(bike);
        when(bookingRepository.findById(7L)).thenReturn(Optional.of(booking));

        assertThat(service.cancel(TIAGO, 7L).status()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
    }

    @Requirement("PDP-41")
    @Test
    void onlyTheOwnerCanCancel() {
        when(bookingRepository.findById(7L)).thenReturn(Optional.of(confirmed(at("10:00"))));

        assertThatThrownBy(() -> service.cancel("beatriz@ua.pt", 7L)).isInstanceOf(NotYourBookingException.class);
    }

    @Requirement("PDP-41")
    @Test
    void aBookingThatIsNoLongerConfirmedCannotBeCancelled() {
        Booking booking = confirmed(at("10:00"));
        booking.cancel();
        when(bookingRepository.findById(7L)).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> service.cancel(TIAGO, 7L))
                .isInstanceOf(BookingRejectedException.class)
                .hasMessage("Only a confirmed booking can be cancelled");
    }

    // --- helpers ---

    private static Instant at(String time) {
        return Instant.parse("2026-12-07T" + time + ":00Z");
    }

    private static CreateBookingRequest request(Instant start, Instant end) {
        return new CreateBookingRequest(2L, BikeType.E_BIKE, start, end);
    }

    private Bike bike(String code, BikeState state, int battery) {
        return new Bike(code, BikeType.E_BIKE, state, battery, biblioteca);
    }

    private void bikes(Bike... bikes) {
        lenient().when(bikeRepository.findByHubIdAndTypeAndStateIn(eq(2L), eq(BikeType.E_BIKE), anyCollection()))
                .thenReturn(List.of(bikes));
    }

    private void overlapping(long count) {
        when(bookingRepository.countOverlapping(eq(2L), eq(BikeType.E_BIKE), eq(BookingStatus.CONFIRMED), any(), any()))
                .thenReturn(count);
    }

    private void mostChargedAvailable(Bike bike) {
        when(bikeRepository.findFirstByHubIdAndTypeAndStateAndBatteryLevelGreaterThanEqualOrderByBatteryLevelDescCodeAsc(
                2L, BikeType.E_BIKE, BikeState.AVAILABLE, MIN_BATTERY)).thenReturn(Optional.of(bike));
    }

    private Booking confirmed(Instant start) {
        return confirmed(start, 10);
    }

    private Booking confirmed(Instant start, int graceMinutes) {
        Booking booking = new Booking(TIAGO, biblioteca, BikeType.E_BIKE, start, start.plusSeconds(3600),
                NOW.minusSeconds(3600), graceMinutes);
        ReflectionTestUtils.setField(booking, "id", 7L);
        return booking;
    }

    private static Hub hub(Long id, String name) {
        Hub hub = new Hub(name, 10);
        ReflectionTestUtils.setField(hub, "id", id);
        return hub;
    }
}
