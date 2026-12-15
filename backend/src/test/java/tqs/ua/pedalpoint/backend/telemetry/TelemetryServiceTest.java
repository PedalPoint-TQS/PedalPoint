package tqs.ua.pedalpoint.backend.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeType;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.metrics.TechnicalMetrics;
import tqs.ua.pedalpoint.backend.rules.UsageRulesService;

@ExtendWith(MockitoExtension.class)
class TelemetryServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-27T10:00:00Z");

    @Mock
    private BikeRepository bikeRepository;

    @Mock
    private HubRepository hubRepository;

    @Mock
    private UsageRulesService usageRules;

    @Mock
    private TechnicalMetrics metrics;

    private TelemetryService service;
    private final Hub residencias = new Hub("Residências", 20);
    private final Hub biblioteca = new Hub("Biblioteca", 15);
    private Bike bike;

    @BeforeEach
    void setUp() {
        lenient().when(usageRules.minBatteryToUse()).thenReturn(20);
        service = new TelemetryService(bikeRepository, hubRepository, Clock.fixed(NOW, ZoneOffset.UTC), usageRules,
                metrics);
        bike = new Bike("EB-001", BikeType.E_BIKE, BikeState.AVAILABLE, 80, residencias);
    }

    @Requirement("PDP-21")
    @Test
    void updatesBatteryHubAndTimeOfTheBike() {
        when(bikeRepository.findByCode("EB-001")).thenReturn(Optional.of(bike));
        when(hubRepository.findByName("Biblioteca")).thenReturn(Optional.of(biblioteca));

        service.onTelemetry(new TelemetryMessage("EB-001", 55, "Biblioteca", "LOCKED", null));

        assertThat(bike.getBatteryLevel()).isEqualTo(55);
        assertThat(bike.getHub()).isSameAs(biblioteca);
        assertThat(bike.getLastTelemetryAt()).isEqualTo(NOW);
        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
    }

    @Requirement("PDP-21")
    @Test
    void aLowBatteryAtAHubStartsCharging() {
        when(bikeRepository.findByCode("EB-001")).thenReturn(Optional.of(bike));

        service.onTelemetry(new TelemetryMessage("EB-001", 19, null, null, null));

        assertThat(bike.getState()).isEqualTo(BikeState.CHARGING);
    }

    @Requirement("PDP-21")
    @Test
    void anUnknownBikeIsIgnored() {
        when(bikeRepository.findByCode("EB-404")).thenReturn(Optional.empty());

        service.onTelemetry(new TelemetryMessage("EB-404", 55, "Biblioteca", null, null));

        assertThat(bike.getBatteryLevel()).isEqualTo(80);
    }

    @Requirement("PDP-21")
    @Test
    void anUnknownHubLeavesTheBikeUntouched() {
        when(bikeRepository.findByCode("EB-001")).thenReturn(Optional.of(bike));
        when(hubRepository.findByName("Marte")).thenReturn(Optional.empty());

        service.onTelemetry(new TelemetryMessage("EB-001", 10, "Marte", null, null));

        assertThat(bike.getBatteryLevel()).isEqualTo(80);
        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
        assertThat(bike.getLastTelemetryAt()).isNull();
    }

    @Requirement("PDP-465")
    @Test
    void recordsTheDelayBetweenTheEmissionAndTheUpdate() {
        when(bikeRepository.findByCode("EB-001")).thenReturn(Optional.of(bike));

        service.onTelemetry(new TelemetryMessage("EB-001", 55, null, "LOCKED", null, NOW.minusSeconds(3)));

        verify(metrics).recordTelemetryLag(Duration.ofSeconds(3));
    }

    @Requirement("PDP-465")
    @Test
    void doesNotMeasureAReadingWithoutEmissionTime() {
        when(bikeRepository.findByCode("EB-001")).thenReturn(Optional.of(bike));

        service.onTelemetry(new TelemetryMessage("EB-001", 55, null, "LOCKED", null));

        verify(metrics, never()).recordTelemetryLag(org.mockito.ArgumentMatchers.any());
    }

    @Requirement("PDP-465")
    @Test
    void doesNotMeasureAReadingThatWasIgnored() {
        when(bikeRepository.findByCode("EB-404")).thenReturn(Optional.empty());

        service.onTelemetry(new TelemetryMessage("EB-404", 55, null, null, null, NOW.minusSeconds(3)));

        verify(metrics, never()).recordTelemetryLag(org.mockito.ArgumentMatchers.any());
    }
}
