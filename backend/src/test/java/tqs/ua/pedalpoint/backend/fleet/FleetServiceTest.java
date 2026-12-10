package tqs.ua.pedalpoint.backend.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeType;
import tqs.ua.pedalpoint.backend.bike.HubNotFoundException;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.rules.UsageRulesService;
import tqs.ua.pedalpoint.backend.ticket.TicketRepository;
import tqs.ua.pedalpoint.backend.ticket.TicketStatus;

/** Unit test of the fleet rules (US-17, US-18): no Spring context, no database. */
@ExtendWith(MockitoExtension.class)
class FleetServiceTest {

    private static final long HUB_ID = 7L;
    private static final long BIKE_ID = 42L;
    private static final int MIN_BATTERY = 20;

    @Mock
    private BikeRepository bikeRepository;

    @Mock
    private HubRepository hubRepository;

    @Mock
    private UsageRulesService usageRules;

    @Mock
    private TicketRepository ticketRepository;

    private FleetService service;
    private Hub hub;

    @BeforeEach
    void setUp() {
        service = new FleetService(bikeRepository, hubRepository, usageRules, ticketRepository);
        hub = new Hub("Biblioteca", 3);
        ReflectionTestUtils.setField(hub, "id", HUB_ID);
    }

    private RegisterBikeRequest request(String code, int battery) {
        return new RegisterBikeRequest(code, BikeType.E_BIKE, HUB_ID, battery);
    }

    private void hubExistsWithParkedBikes(long parked) {
        when(hubRepository.findById(HUB_ID)).thenReturn(Optional.of(hub));
        when(bikeRepository.existsByCode(any())).thenReturn(false);
        when(bikeRepository.countByHubIdAndStateNot(HUB_ID, BikeState.RETIRED)).thenReturn(parked);
    }

    private Bike bikeInState(BikeState state, int battery) {
        Bike bike = new Bike("EB-101", BikeType.E_BIKE, state, battery, hub);
        ReflectionTestUtils.setField(bike, "id", BIKE_ID);
        when(bikeRepository.findById(BIKE_ID)).thenReturn(Optional.of(bike));
        return bike;
    }

    // --- list the fleet (PDP-51) ---

    @Requirement("PDP-51")
    @Test
    void theFleetIsEveryEBikeTheRepositoryReturnsInItsOrderWithTheHub() {
        Bike retired = new Bike("EB-102", BikeType.CARGO_E_BIKE, BikeState.RETIRED, 55, hub);
        Bike available = new Bike("EB-101", BikeType.E_BIKE, BikeState.AVAILABLE, 90, hub);
        when(bikeRepository.findFleet(null, null)).thenReturn(List.of(available, retired));

        List<FleetBikeDto> fleet = service.findFleet(null, null);

        assertThat(fleet).extracting(FleetBikeDto::code).containsExactly("EB-101", "EB-102");
        assertThat(fleet.get(1).state()).isEqualTo(BikeState.RETIRED);
        assertThat(fleet.get(1).type()).isEqualTo(BikeType.CARGO_E_BIKE);
        assertThat(fleet.get(1).batteryLevel()).isEqualTo(55);
        assertThat(fleet.get(1).hubId()).isEqualTo(HUB_ID);
        assertThat(fleet.get(1).hub()).isEqualTo("Biblioteca");
    }

    @Requirement("PDP-51")
    @Test
    void theHubAndStateFiltersArePassedToTheRepository() {
        Bike charging = new Bike("EB-103", BikeType.E_BIKE, BikeState.CHARGING, 10, hub);
        when(bikeRepository.findFleet(HUB_ID, BikeState.CHARGING)).thenReturn(List.of(charging));

        assertThat(service.findFleet(HUB_ID, BikeState.CHARGING)).extracting(FleetBikeDto::code)
                .containsExactly("EB-103");
    }

    @Requirement("PDP-51")
    @Test
    void anEBikeInUseHasNoHub() {
        Bike inUse = new Bike("EB-104", BikeType.E_BIKE, BikeState.IN_USE, 70, null);
        when(bikeRepository.findFleet(null, BikeState.IN_USE)).thenReturn(List.of(inUse));

        FleetBikeDto dto = service.findFleet(null, BikeState.IN_USE).getFirst();

        assertThat(dto.hubId()).isNull();
        assertThat(dto.hub()).isNull();
    }

    @Requirement("PDP-51")
    @Test
    void anEmptyFleetIsAnEmptyList() {
        when(bikeRepository.findFleet(HUB_ID, null)).thenReturn(List.of());

        assertThat(service.findFleet(HUB_ID, null)).isEmpty();
    }

    // --- register a hub (US-16) ---

    private RegisterHubRequest hubRequest(String name, Double latitude, Double longitude, Integer capacity) {
        return new RegisterHubRequest(name, latitude, longitude, capacity);
    }

    @Requirement("PDP-57")
    @Test
    void registerHubSavesTheHubWithItsLocationAndCapacity() {
        when(hubRepository.existsByNameIgnoreCase("Reitoria")).thenReturn(false);
        when(hubRepository.saveAndFlush(any(Hub.class))).thenAnswer(call -> call.getArgument(0));

        FleetHubDto created = service.registerHub(hubRequest("Reitoria", 40.6303, -8.6574, 6));

        ArgumentCaptor<Hub> saved = ArgumentCaptor.forClass(Hub.class);
        verify(hubRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("Reitoria");
        assertThat(saved.getValue().getCapacity()).isEqualTo(6);
        assertThat(saved.getValue().getLatitude()).isEqualTo(40.6303);
        assertThat(saved.getValue().getLongitude()).isEqualTo(-8.6574);
        assertThat(created.name()).isEqualTo("Reitoria");
        assertThat(created.capacity()).isEqualTo(6);
    }

    @Requirement("PDP-57")
    @Test
    void registerHubSavesTheNameWithoutSurroundingSpaces() {
        when(hubRepository.existsByNameIgnoreCase("Reitoria")).thenReturn(false);
        when(hubRepository.saveAndFlush(any(Hub.class))).thenAnswer(call -> call.getArgument(0));

        service.registerHub(hubRequest("  Reitoria ", 40.6303, -8.6574, 6));

        ArgumentCaptor<Hub> saved = ArgumentCaptor.forClass(Hub.class);
        verify(hubRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("Reitoria");
    }

    @Requirement("PDP-57")
    @ParameterizedTest
    @CsvSource({ "90,180", "-90,-180", "0,0", "40.6303,-8.6574" })
    void registerHubAcceptsTheLimitsOfTheLocation(double latitude, double longitude) {
        when(hubRepository.saveAndFlush(any(Hub.class))).thenAnswer(call -> call.getArgument(0));

        FleetHubDto created = service.registerHub(hubRequest("Reitoria", latitude, longitude, 1));

        assertThat(created.latitude()).isEqualTo(latitude);
        assertThat(created.longitude()).isEqualTo(longitude);
    }

    @Requirement("PDP-57")
    @ParameterizedTest
    @CsvSource({ "90.0001,0", "-90.0001,0", "0,180.0001", "0,-180.0001", "91,-8.6574", "40.6303,-181" })
    void registerHubRejectsALocationOutsideTheRange(double latitude, double longitude) {
        assertThatThrownBy(() -> service.registerHub(hubRequest("Reitoria", latitude, longitude, 6)))
                .isInstanceOf(InvalidHubException.class).hasMessage("Invalid location");
        verify(hubRepository, never()).saveAndFlush(any());
    }

    @Requirement("PDP-57")
    @Test
    void registerHubRejectsAMissingOrNotANumberLocation() {
        assertThatThrownBy(() -> service.registerHub(hubRequest("Reitoria", null, -8.6574, 6)))
                .isInstanceOf(InvalidHubException.class).hasMessage("Invalid location");
        assertThatThrownBy(() -> service.registerHub(hubRequest("Reitoria", 40.6303, null, 6)))
                .isInstanceOf(InvalidHubException.class).hasMessage("Invalid location");
        assertThatThrownBy(() -> service.registerHub(hubRequest("Reitoria", Double.NaN, -8.6574, 6)))
                .isInstanceOf(InvalidHubException.class).hasMessage("Invalid location");
        verify(hubRepository, never()).saveAndFlush(any());
    }

    @Requirement("PDP-57")
    @ParameterizedTest
    @CsvSource({ "0", "-1", "-2" })
    void registerHubRejectsACapacityThatIsNotGreaterThanZero(int capacity) {
        assertThatThrownBy(() -> service.registerHub(hubRequest("Reitoria", 40.6303, -8.6574, capacity)))
                .isInstanceOf(InvalidHubException.class).hasMessage("Capacity must be greater than 0");
        verify(hubRepository, never()).saveAndFlush(any());
    }

    @Requirement("PDP-57")
    @Test
    void registerHubRejectsAMissingCapacity() {
        assertThatThrownBy(() -> service.registerHub(hubRequest("Reitoria", 40.6303, -8.6574, null)))
                .isInstanceOf(InvalidHubException.class).hasMessage("Capacity must be greater than 0");
    }

    @Requirement("PDP-57")
    @Test
    void registerHubRejectsANameThatAlreadyExistsIgnoringCase() {
        when(hubRepository.existsByNameIgnoreCase("biblioteca")).thenReturn(true);

        assertThatThrownBy(() -> service.registerHub(hubRequest("biblioteca", 40.64, -8.65, 4)))
                .isInstanceOf(FleetRejectedException.class).hasMessage("Hub name already exists");
        verify(hubRepository, never()).saveAndFlush(any());
    }

    @Requirement("PDP-57")
    @Test
    void registerHubTurnsAConcurrentDuplicateIntoTheSameRejection() {
        when(hubRepository.existsByNameIgnoreCase("Reitoria")).thenReturn(false);
        when(hubRepository.saveAndFlush(any(Hub.class))).thenThrow(new DataIntegrityViolationException("unique"));

        assertThatThrownBy(() -> service.registerHub(hubRequest("Reitoria", 40.6303, -8.6574, 6)))
                .isInstanceOf(FleetRejectedException.class).hasMessage("Hub name already exists");
    }

    // --- register (US-17) ---

    @Requirement("PDP-46")
    @ParameterizedTest
    @CsvSource({ "0,CHARGING", "19,CHARGING", "20,AVAILABLE", "100,AVAILABLE" })
    void registerSetsTheStateFromTheBatteryAroundTheMinimum(int battery, BikeState expected) {
        hubExistsWithParkedBikes(0);
        when(usageRules.minBatteryToUse()).thenReturn(MIN_BATTERY);
        when(bikeRepository.saveAndFlush(any(Bike.class))).thenAnswer(call -> call.getArgument(0));

        FleetBikeDto created = service.register(request("EB-101", battery));

        assertThat(created.state()).isEqualTo(expected);
        assertThat(created.batteryLevel()).isEqualTo(battery);
        assertThat(created.hub()).isEqualTo("Biblioteca");
    }

    @Requirement("PDP-46")
    @Test
    void registerSavesTheCodeWithoutSurroundingSpaces() {
        hubExistsWithParkedBikes(0);
        when(usageRules.minBatteryToUse()).thenReturn(MIN_BATTERY);
        when(bikeRepository.saveAndFlush(any(Bike.class))).thenAnswer(call -> call.getArgument(0));

        service.register(request("  EB-101 ", 80));

        ArgumentCaptor<Bike> saved = ArgumentCaptor.forClass(Bike.class);
        verify(bikeRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getCode()).isEqualTo("EB-101");
    }

    @Requirement("PDP-46")
    @Test
    void registerRejectsACodeThatAlreadyExists() {
        when(hubRepository.findById(HUB_ID)).thenReturn(Optional.of(hub));
        when(bikeRepository.existsByCode("EB-101")).thenReturn(true);

        assertThatThrownBy(() -> service.register(request("EB-101", 80)))
                .isInstanceOf(FleetRejectedException.class).hasMessage("E-bike code already exists");
        verify(bikeRepository, never()).saveAndFlush(any());
    }

    @Requirement("PDP-46")
    @Test
    void registerRejectsAFullHub() {
        hubExistsWithParkedBikes(3);

        assertThatThrownBy(() -> service.register(request("EB-101", 80)))
                .isInstanceOf(FleetRejectedException.class).hasMessage("This hub is full");
        verify(bikeRepository, never()).saveAndFlush(any());
    }

    @Requirement("PDP-46")
    @Test
    void registerAcceptsTheLastFreeDock() {
        hubExistsWithParkedBikes(2);
        when(usageRules.minBatteryToUse()).thenReturn(MIN_BATTERY);
        when(bikeRepository.saveAndFlush(any(Bike.class))).thenAnswer(call -> call.getArgument(0));

        assertThat(service.register(request("EB-101", 80)).state()).isEqualTo(BikeState.AVAILABLE);
    }

    @Requirement("PDP-46")
    @Test
    void registerRejectsAnUnknownHub() {
        when(hubRepository.findById(HUB_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.register(request("EB-101", 80))).isInstanceOf(HubNotFoundException.class);
        verify(bikeRepository, never()).saveAndFlush(any());
    }

    @Requirement("PDP-46")
    @Test
    void registerReportsADuplicateCodeThatTheUniqueIndexCaught() {
        hubExistsWithParkedBikes(0);
        when(usageRules.minBatteryToUse()).thenReturn(MIN_BATTERY);
        when(bikeRepository.saveAndFlush(any(Bike.class))).thenThrow(new DataIntegrityViolationException("duplicate"));

        assertThatThrownBy(() -> service.register(request("EB-101", 80)))
                .isInstanceOf(FleetRejectedException.class).hasMessage("E-bike code already exists");
    }

    // --- retire (US-18) ---

    @Requirement("PDP-46")
    @ParameterizedTest
    @EnumSource(value = BikeState.class, names = { "AVAILABLE", "CHARGING", "MAINTENANCE" })
    void retireAcceptsTheStatesThatAreNotInTheService(BikeState state) {
        Bike bike = bikeInState(state, 55);

        FleetBikeDto retired = service.retire(BIKE_ID);

        assertThat(retired.state()).isEqualTo(BikeState.RETIRED);
        assertThat(bike.getState()).isEqualTo(BikeState.RETIRED);
        assertThat(bike.getBatteryLevel()).isEqualTo(55);
        assertThat(bike.getHub()).isSameAs(hub);
    }

    @Requirement("PDP-46")
    @Test
    void retireRejectsAReservedBikeAndLeavesItReserved() {
        Bike bike = bikeInState(BikeState.RESERVED, 80);

        assertThatThrownBy(() -> service.retire(BIKE_ID))
                .isInstanceOf(FleetRejectedException.class).hasMessage("This e-bike is reserved");
        assertThat(bike.getState()).isEqualTo(BikeState.RESERVED);
    }

    @Requirement("PDP-46")
    @Test
    void retireRejectsABikeInUseAndLeavesItInUse() {
        Bike bike = bikeInState(BikeState.IN_USE, 80);

        assertThatThrownBy(() -> service.retire(BIKE_ID))
                .isInstanceOf(FleetRejectedException.class).hasMessage("This e-bike is in use");
        assertThat(bike.getState()).isEqualTo(BikeState.IN_USE);
    }

    @Requirement("PDP-46")
    @Test
    void retireRejectsABikeThatIsAlreadyRetired() {
        bikeInState(BikeState.RETIRED, 80);

        assertThatThrownBy(() -> service.retire(BIKE_ID))
                .isInstanceOf(FleetRejectedException.class).hasMessage("This e-bike is already retired");
    }

    @Requirement("PDP-46")
    @Test
    void retireRejectsAnUnknownBike() {
        when(bikeRepository.findById(BIKE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.retire(BIKE_ID)).isInstanceOf(FleetBikeNotFoundException.class);
    }

    // --- reactivate (US-18) ---

    @Requirement("PDP-46")
    @ParameterizedTest
    @CsvSource({ "80,AVAILABLE", "20,AVAILABLE", "19,CHARGING", "0,CHARGING" })
    void reactivateReturnsAvailableOrChargingAroundTheMinimumBattery(int battery, BikeState expected) {
        Bike bike = bikeInState(BikeState.RETIRED, battery);
        when(bikeRepository.countByHubIdAndStateNot(HUB_ID, BikeState.RETIRED)).thenReturn(0L);
        when(usageRules.minBatteryToUse()).thenReturn(MIN_BATTERY);

        FleetBikeDto back = service.reactivate(BIKE_ID);

        assertThat(back.state()).isEqualTo(expected);
        assertThat(bike.getState()).isEqualTo(expected);
    }

    @Requirement("PDP-62")
    @ParameterizedTest
    @CsvSource({ "80", "19" })
    void aReactivatedEBikeWithAnOpenTicketGoesBackToMaintenance(int battery) {
        Bike bike = bikeInState(BikeState.RETIRED, battery);
        when(bikeRepository.countByHubIdAndStateNot(HUB_ID, BikeState.RETIRED)).thenReturn(0L);
        when(usageRules.minBatteryToUse()).thenReturn(MIN_BATTERY);
        when(ticketRepository.existsByBikeIdAndStatus(BIKE_ID, TicketStatus.OPEN)).thenReturn(true);

        FleetBikeDto back = service.reactivate(BIKE_ID);

        assertThat(back.state()).isEqualTo(BikeState.MAINTENANCE);
        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);
    }

    @Requirement("PDP-46")
    @ParameterizedTest
    @EnumSource(value = BikeState.class, mode = EnumSource.Mode.EXCLUDE, names = "RETIRED")
    void reactivateRejectsABikeThatIsNotRetired(BikeState state) {
        Bike bike = bikeInState(state, 80);

        assertThatThrownBy(() -> service.reactivate(BIKE_ID))
                .isInstanceOf(FleetRejectedException.class).hasMessage("Only a retired e-bike can be reactivated");
        assertThat(bike.getState()).isEqualTo(state);
    }

    @Requirement("PDP-46")
    @Test
    void reactivateNeedsAFreeDockAtTheHub() {
        Bike bike = bikeInState(BikeState.RETIRED, 80);
        when(bikeRepository.countByHubIdAndStateNot(HUB_ID, BikeState.RETIRED)).thenReturn(3L);

        assertThatThrownBy(() -> service.reactivate(BIKE_ID))
                .isInstanceOf(FleetRejectedException.class).hasMessage("This hub is full");
        assertThat(bike.getState()).isEqualTo(BikeState.RETIRED);
    }

    @Requirement("PDP-46")
    @Test
    void reactivateRejectsAnUnknownBike() {
        when(bikeRepository.findById(BIKE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reactivate(BIKE_ID)).isInstanceOf(FleetBikeNotFoundException.class);
    }
}
