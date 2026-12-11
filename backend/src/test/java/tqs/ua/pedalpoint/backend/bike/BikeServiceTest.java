package tqs.ua.pedalpoint.backend.bike;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.rules.UsageRulesService;

/** Unit test: no Spring context, no database. */
@ExtendWith(MockitoExtension.class)
class BikeServiceTest {

    private static final long HUB_ID = 1L;
    private static final int MIN_BATTERY = 20;

    @Mock
    private BikeRepository bikeRepository;

    @Mock
    private HubRepository hubRepository;

    @Mock
    private UsageRulesService usageRules;

    private BikeService bikeService;

    @BeforeEach
    void setUp() {
        lenient().when(usageRules.minBatteryToUse()).thenReturn(MIN_BATTERY);
        bikeService = new BikeService(bikeRepository, hubRepository, usageRules);
    }

    @Requirement("PDP-20")
    @Test
    void findAvailableAtHub_withoutType_asksForAvailableBikesAboveMinimumBattery() {
        Hub hub = new Hub("Residências", 20);
        when(hubRepository.existsById(HUB_ID)).thenReturn(true);
        when(bikeRepository.findByHubIdAndStateAndBatteryLevelGreaterThanEqualOrderByBatteryLevelDescCodeAsc(
                HUB_ID, BikeState.AVAILABLE, MIN_BATTERY))
                .thenReturn(List.of(new Bike("EB-001", BikeType.E_BIKE, BikeState.AVAILABLE, 80, hub)));

        List<BikeDto> result = bikeService.findAvailableAtHub(HUB_ID, null);

        assertThat(result).extracting(BikeDto::code, BikeDto::type, BikeDto::batteryLevel)
                .containsExactly(tuple("EB-001", BikeType.E_BIKE, 80));
        verify(bikeRepository, never())
                .findByHubIdAndTypeAndStateAndBatteryLevelGreaterThanEqualOrderByBatteryLevelDescCodeAsc(
                        anyLong(), any(), any(), anyInt());
    }

    @Requirement("PDP-20")
    @Test
    void findAvailableAtHub_withType_filtersByThatType() {
        when(hubRepository.existsById(HUB_ID)).thenReturn(true);
        when(bikeRepository.findByHubIdAndTypeAndStateAndBatteryLevelGreaterThanEqualOrderByBatteryLevelDescCodeAsc(
                HUB_ID, BikeType.CARGO_E_BIKE, BikeState.AVAILABLE, MIN_BATTERY))
                .thenReturn(List.of());

        assertThat(bikeService.findAvailableAtHub(HUB_ID, BikeType.CARGO_E_BIKE)).isEmpty();

        verify(bikeRepository)
                .findByHubIdAndTypeAndStateAndBatteryLevelGreaterThanEqualOrderByBatteryLevelDescCodeAsc(
                        HUB_ID, BikeType.CARGO_E_BIKE, BikeState.AVAILABLE, MIN_BATTERY);
    }

    @Requirement("PDP-20")
    @Test
    void findAvailableAtHub_unknownHub_throwsHubNotFound() {
        when(hubRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> bikeService.findAvailableAtHub(99L, null))
                .isInstanceOf(HubNotFoundException.class)
                .hasMessageContaining("99");
        verifyNoInteractions(bikeRepository);
    }
}
