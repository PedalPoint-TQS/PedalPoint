package tqs.ua.pedalpoint.backend.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubDto;
import tqs.ua.pedalpoint.backend.hub.HubRepository;

@ExtendWith(MockitoExtension.class)
class HubCapacityServiceTest {

    private static final long HUB_ID = 7L;

    @Mock
    private HubRepository hubRepository;
    @Mock
    private BikeRepository bikeRepository;

    private HubCapacityService service;
    private Hub hub;

    @BeforeEach
    void setUp() {
        service = new HubCapacityService(hubRepository, bikeRepository);
        hub = new Hub("Reitoria", 6);
    }

    private void hubWithParkedBikes(long parked) {
        when(hubRepository.findById(HUB_ID)).thenReturn(Optional.of(hub));
        when(bikeRepository.countByHubIdAndStateNot(HUB_ID, BikeState.RETIRED)).thenReturn(parked);
    }

    @Requirement("PDP-477")
    @Test
    void changesTheCapacityAndReturnsTheHub() {
        hubWithParkedBikes(3);

        HubDto changed = service.changeCapacity(HUB_ID, 10);

        assertThat(changed.capacity()).isEqualTo(10);
        assertThat(changed.name()).isEqualTo("Reitoria");
        assertThat(hub.getCapacity()).isEqualTo(10);
    }

    @Requirement("PDP-477")
    @Test
    void theCapacityCanBeExactlyTheNumberOfParkedEBikes() {
        hubWithParkedBikes(4);

        assertThat(service.changeCapacity(HUB_ID, 4).capacity()).isEqualTo(4);
    }

    @Requirement("PDP-477")
    @Test
    void aCapacityBelowTheParkedEBikesIsRejectedAndTheHubKeepsItsCapacity() {
        hubWithParkedBikes(4);

        assertThatThrownBy(() -> service.changeCapacity(HUB_ID, 3))
                .isInstanceOf(HubCapacityConflictException.class)
                .hasMessage("The hub has 4 e-bikes");
        assertThat(hub.getCapacity()).isEqualTo(6);
    }

    @Requirement("PDP-477")
    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    void aCapacityThatIsNotGreaterThanZeroIsRejectedBeforeReadingTheHub(Integer capacity) {
        assertThatThrownBy(() -> service.changeCapacity(HUB_ID, capacity))
                .isInstanceOf(InvalidHubCapacityException.class)
                .hasMessage("Capacity must be greater than 0");
        verifyNoInteractions(hubRepository, bikeRepository);
    }

    @Requirement("PDP-477")
    @Test
    void anUnknownHubIsNotFound() {
        when(hubRepository.findById(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.changeCapacity(HUB_ID, 10)).isInstanceOf(HubNotFoundException.class);
        verifyNoInteractions(bikeRepository);
    }
}
