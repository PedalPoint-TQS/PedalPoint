package tqs.ua.pedalpoint.backend.ticket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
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
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeType;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.rules.UsageRulesService;
import tqs.ua.pedalpoint.backend.user.AppUser;
import tqs.ua.pedalpoint.backend.user.AppUserRepository;
import tqs.ua.pedalpoint.backend.user.Role;
import tqs.ua.pedalpoint.backend.user.UserProfile;

/** Unit test of the ticket rules (US-25 to US-27, R18-R20, R30): no Spring context, no database. */
@ExtendWith(MockitoExtension.class)
class TicketServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-07T09:00:00Z");
    private static final int MIN_BATTERY = 20;
    private static final String SOFIA = "sofia@ua.pt";

    @Mock
    private TicketRepository ticketRepository;

    @Mock
    private BikeRepository bikeRepository;

    @Mock
    private AppUserRepository userRepository;

    @Mock
    private UsageRulesService usageRules;

    private TicketService service;
    private Hub hub;

    @BeforeEach
    void setUp() {
        TicketProperties properties = new TicketProperties(Duration.ofHours(24), Duration.ofHours(72));
        service = new TicketService(ticketRepository, bikeRepository, userRepository, usageRules, properties,
                Clock.fixed(NOW, ZoneOffset.UTC));
        hub = new Hub("Biblioteca", 8);
        lenient().when(ticketRepository.save(any(MaintenanceTicket.class))).thenAnswer(call -> call.getArgument(0));
    }

    private Bike bike(String code, BikeState state, int battery) {
        Bike bike = new Bike(code, BikeType.E_BIKE, state, battery, hub);
        ReflectionTestUtils.setField(bike, "id", 3L);
        lenient().when(bikeRepository.findByCode(code)).thenReturn(Optional.of(bike));
        return bike;
    }

    private MaintenanceTicket ticket(long id, Bike bike, TicketSeverity severity, Instant deadline) {
        MaintenanceTicket ticket = new MaintenanceTicket(bike, TicketType.REPAIR, severity, null,
                deadline.minus(Duration.ofHours(24)), deadline);
        ReflectionTestUtils.setField(ticket, "id", id);
        lenient().when(ticketRepository.findById(id)).thenReturn(Optional.of(ticket));
        return ticket;
    }

    private void account(String email, Role role) {
        when(userRepository.findByEmail(email))
                .thenReturn(Optional.of(new AppUser(email, "hash", role, UserProfile.STUDENT)));
    }

    // --- open (US-25) ---

    @Requirement("PDP-62")
    @ParameterizedTest(name = "{0}: deadline {1}")
    @CsvSource({ "CRITICAL, 2026-12-08T09:00:00Z", "NORMAL, 2026-12-10T09:00:00Z" })
    void theDeadlineDependsOnTheSeverity(TicketSeverity severity, Instant deadline) {
        bike("EB-003", BikeState.AVAILABLE, 80);

        TicketDto ticket = service.open(new OpenTicketRequest("EB-003", TicketType.REPAIR, severity, "Brakes"));

        assertThat(ticket.openedAt()).isEqualTo(NOW);
        assertThat(ticket.slaDeadline()).isEqualTo(deadline);
        assertThat(ticket.status()).isEqualTo(TicketStatus.OPEN);
        assertThat(ticket.description()).isEqualTo("Brakes");
        assertThat(ticket.outOfSla()).isFalse();
    }

    @Requirement("PDP-62")
    @ParameterizedTest
    @EnumSource(value = BikeState.class, names = { "AVAILABLE", "CHARGING", "MAINTENANCE" })
    void openingATicketPutsTheEBikeInMaintenance(BikeState state) {
        Bike bike = bike("EB-003", state, 80);

        service.open(new OpenTicketRequest(" EB-003 ", TicketType.BATTERY_SWAP, TicketSeverity.NORMAL, "  "));

        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);
        verify(ticketRepository).save(any(MaintenanceTicket.class));
    }

    @Requirement("PDP-62")
    @ParameterizedTest
    @EnumSource(value = BikeState.class, names = { "RESERVED", "IN_USE", "RETIRED" })
    void aTicketCannotBeOpenedForAReservedUsedOrRetiredEBike(BikeState state) {
        Bike bike = bike("EB-003", state, 80);
        OpenTicketRequest request = new OpenTicketRequest("EB-003", TicketType.REPAIR, TicketSeverity.CRITICAL, null);

        assertThatThrownBy(() -> service.open(request))
                .isInstanceOf(TicketRejectedException.class)
                .hasMessage(TicketService.CANNOT_OPEN);
        assertThat(bike.getState()).isEqualTo(state);
        verify(ticketRepository, never()).save(any());
    }

    @Requirement("PDP-62")
    @Test
    void anUnknownEBikeIsNotFound() {
        when(bikeRepository.findByCode("EB-999")).thenReturn(Optional.empty());
        OpenTicketRequest request = new OpenTicketRequest("EB-999", TicketType.REPAIR, TicketSeverity.CRITICAL, null);

        assertThatThrownBy(() -> service.open(request)).isInstanceOf(TicketNotFoundException.class);
    }

    // --- assign (US-25) ---

    @Requirement("PDP-62")
    @Test
    void aTicketIsAssignedToATechnician() {
        MaintenanceTicket ticket = ticket(1L, bike("EB-003", BikeState.MAINTENANCE, 80), TicketSeverity.CRITICAL,
                NOW.plus(Duration.ofHours(24)));
        account(SOFIA, Role.TECHNICIAN);

        TicketDto dto = service.assign(1L, " Sofia@UA.pt ");

        assertThat(dto.technicianEmail()).isEqualTo(SOFIA);
        assertThat(ticket.isAssignedTo(SOFIA)).isTrue();
    }

    @Requirement("PDP-62")
    @ParameterizedTest
    @EnumSource(value = Role.class, names = "TECHNICIAN", mode = EnumSource.Mode.EXCLUDE)
    void aTicketIsOnlyAssignedToATechnician(Role role) {
        MaintenanceTicket ticket = ticket(1L, bike("EB-003", BikeState.MAINTENANCE, 80), TicketSeverity.CRITICAL,
                NOW.plus(Duration.ofHours(24)));
        account("tiago@ua.pt", role);

        assertThatThrownBy(() -> service.assign(1L, "tiago@ua.pt"))
                .isInstanceOf(TicketRejectedException.class)
                .hasMessage(TicketService.NOT_TECHNICIAN);
        assertThat(ticket.getTechnicianEmail()).isNull();
    }

    @Requirement("PDP-62")
    @Test
    void aClosedTicketCannotBeAssigned() {
        MaintenanceTicket ticket = ticket(1L, bike("EB-003", BikeState.AVAILABLE, 80), TicketSeverity.CRITICAL,
                NOW.plus(Duration.ofHours(24)));
        ticket.close(NOW);
        account(SOFIA, Role.TECHNICIAN);

        assertThatThrownBy(() -> service.assign(1L, SOFIA))
                .isInstanceOf(TicketRejectedException.class)
                .hasMessage(TicketService.ALREADY_CLOSED);
    }

    @Requirement("PDP-62")
    @Test
    void anUnknownTicketOrAccountIsNotFound() {
        when(ticketRepository.findById(9L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.assign(9L, SOFIA)).isInstanceOf(TicketNotFoundException.class);

        ticket(1L, bike("EB-003", BikeState.MAINTENANCE, 80), TicketSeverity.CRITICAL, NOW.plusSeconds(60));
        when(userRepository.findByEmail("nobody@ua.pt")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.assign(1L, "nobody@ua.pt")).isInstanceOf(TicketNotFoundException.class);
    }

    // --- lists (US-26, US-27) ---

    @Requirement("PDP-62")
    @Test
    void myTicketsAreOrderedBySeverityThenByDeadline() {
        Bike bike = bike("EB-003", BikeState.MAINTENANCE, 80);
        MaintenanceTicket normalSoon = ticket(1L, bike, TicketSeverity.NORMAL, NOW.plus(Duration.ofHours(1)));
        MaintenanceTicket criticalLate = ticket(2L, bike, TicketSeverity.CRITICAL, NOW.plus(Duration.ofHours(3)));
        MaintenanceTicket criticalSoon = ticket(3L, bike, TicketSeverity.CRITICAL, NOW.plus(Duration.ofHours(2)));
        when(ticketRepository.findByTechnicianEmailAndStatus(SOFIA, TicketStatus.OPEN))
                .thenReturn(List.of(normalSoon, criticalLate, criticalSoon));

        List<TicketDto> mine = service.mine("SOFIA@ua.pt");

        assertThat(mine).extracting(TicketDto::id).containsExactly(3L, 2L, 1L);
    }

    @Requirement("PDP-62")
    @Test
    void theListMarksTheOpenTicketsPastTheirDeadline() {
        Bike bike = bike("EB-003", BikeState.MAINTENANCE, 80);
        MaintenanceTicket late = ticket(1L, bike, TicketSeverity.CRITICAL, NOW.minusSeconds(60));
        MaintenanceTicket onTime = ticket(2L, bike, TicketSeverity.CRITICAL, NOW);
        when(ticketRepository.findByStatus(TicketStatus.OPEN)).thenReturn(List.of(onTime, late));

        List<TicketDto> open = service.list(TicketStatus.OPEN);

        assertThat(open).extracting(TicketDto::id, TicketDto::outOfSla)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(1L, true),
                        org.assertj.core.groups.Tuple.tuple(2L, false));
    }

    @Requirement("PDP-62")
    @Test
    void withoutAStatusEveryTicketIsListed() {
        when(ticketRepository.findAllBy()).thenReturn(List.of());

        assertThat(service.list(null)).isEmpty();
        verify(ticketRepository).findAllBy();
    }

    // --- close (US-26, US-27) ---

    @Requirement("PDP-62")
    @ParameterizedTest(name = "battery {0}% -> {1}")
    @CsvSource({ "80, AVAILABLE", "20, AVAILABLE", "19, CHARGING" })
    void closingTheLastOpenTicketReturnsTheEBikeToService(int battery, BikeState expected) {
        Bike bike = bike("EB-003", BikeState.MAINTENANCE, battery);
        MaintenanceTicket ticket = ticket(1L, bike, TicketSeverity.CRITICAL, NOW.plus(Duration.ofHours(1)));
        ticket.assignTo(SOFIA);
        when(ticketRepository.existsByBikeIdAndStatusAndIdNot(3L, TicketStatus.OPEN, 1L)).thenReturn(false);
        when(usageRules.minBatteryToUse()).thenReturn(MIN_BATTERY);

        TicketDto dto = service.close(1L, SOFIA);

        assertThat(dto.status()).isEqualTo(TicketStatus.CLOSED);
        assertThat(dto.closedAt()).isEqualTo(NOW);
        assertThat(dto.slaBreached()).isFalse();
        assertThat(bike.getState()).isEqualTo(expected);
    }

    @Requirement("PDP-62")
    @Test
    void theEBikeStaysInMaintenanceWhileAnotherTicketIsOpen() {
        Bike bike = bike("EB-003", BikeState.MAINTENANCE, 80);
        MaintenanceTicket ticket = ticket(1L, bike, TicketSeverity.CRITICAL, NOW.plus(Duration.ofHours(1)));
        ticket.assignTo(SOFIA);
        when(ticketRepository.existsByBikeIdAndStatusAndIdNot(3L, TicketStatus.OPEN, 1L)).thenReturn(true);

        service.close(1L, SOFIA);

        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);
        verify(usageRules, never()).minBatteryToUse();
    }

    @Requirement("PDP-62")
    @Test
    void aTicketClosedAfterItsDeadlineIsAnSlaBreach() {
        MaintenanceTicket ticket = ticket(1L, bike("EB-003", BikeState.MAINTENANCE, 80), TicketSeverity.CRITICAL,
                NOW.minusSeconds(60));
        ticket.assignTo(SOFIA);
        when(ticketRepository.existsByBikeIdAndStatusAndIdNot(anyLong(), eq(TicketStatus.OPEN), anyLong()))
                .thenReturn(true);

        TicketDto dto = service.close(1L, SOFIA);

        assertThat(dto.slaBreached()).isTrue();
        assertThat(dto.outOfSla()).isTrue();
    }

    @Requirement("PDP-62")
    @Test
    void aTechnicianCannotCloseATicketAssignedToSomeoneElse() {
        Bike bike = bike("EB-003", BikeState.MAINTENANCE, 80);
        MaintenanceTicket ticket = ticket(1L, bike, TicketSeverity.CRITICAL, NOW.plus(Duration.ofHours(1)));
        ticket.assignTo("joao@ua.pt");

        assertThatThrownBy(() -> service.close(1L, SOFIA))
                .isInstanceOf(NotYourTicketException.class)
                .hasMessage(TicketService.NOT_YOURS);
        assertThat(ticket.isOpen()).isTrue();
        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);
    }

    @Requirement("PDP-62")
    @Test
    void anUnassignedTicketCannotBeClosed() {
        ticket(1L, bike("EB-003", BikeState.MAINTENANCE, 80), TicketSeverity.CRITICAL, NOW.plus(Duration.ofHours(1)));

        assertThatThrownBy(() -> service.close(1L, SOFIA)).isInstanceOf(NotYourTicketException.class);
    }

    @Requirement("PDP-62")
    @Test
    void aClosedTicketCannotBeClosedAgain() {
        MaintenanceTicket ticket = ticket(1L, bike("EB-003", BikeState.AVAILABLE, 80), TicketSeverity.CRITICAL,
                NOW.plus(Duration.ofHours(1)));
        ticket.assignTo(SOFIA);
        ticket.close(NOW.minusSeconds(60));

        assertThatThrownBy(() -> service.close(1L, SOFIA))
                .isInstanceOf(TicketRejectedException.class)
                .hasMessage(TicketService.ALREADY_CLOSED);
        assertThat(ticket.getClosedAt()).isEqualTo(NOW.minusSeconds(60));
    }

    // --- configuration ---

    @Requirement("PDP-62")
    @Test
    void theDeadlinesMustBePositive() {
        Duration day = Duration.ofHours(24);
        assertThatThrownBy(() -> new TicketProperties(Duration.ZERO, day)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TicketProperties(day, null)).isInstanceOf(IllegalArgumentException.class);
        assertThat(new TicketProperties(day, Duration.ofHours(72)).deadlineFor(TicketSeverity.NORMAL))
                .isEqualTo(Duration.ofHours(72));
    }
}
