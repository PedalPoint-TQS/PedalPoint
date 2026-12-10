package tqs.ua.pedalpoint.backend.bike;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.Test;

import tqs.ua.pedalpoint.backend.hub.Hub;

/** The position reported by telemetry and the state changes of an e-bike at the start and end of a trip. */
class BikeTripTest {

    private static final Instant NOW = Instant.parse("2026-12-07T09:00:00Z");
    private static final int MIN = 20;

    private final Hub residencias = new Hub("Residências", 20);
    private final Hub biblioteca = new Hub("Biblioteca", 15);

    @Requirement("PDP-38")
    @Test
    void duringATripTheReportedHubAndLockAreKeptButTheBikeIsNotParked() {
        Bike bike = inUse();

        bike.recordTelemetry(60, biblioteca, Bike.LOCKED, NOW, MIN);

        assertThat(bike.getHub()).isNull();
        assertThat(bike.getReportedHub()).isSameAs(biblioteca);
        assertThat(bike.isLockedAtHub()).isTrue();
    }

    @Requirement("PDP-38")
    @Test
    void notLockedAtAHubWhenUnlockedOrOutsideAHub() {
        Bike unlocked = inUse();
        unlocked.recordTelemetry(60, biblioteca, "UNLOCKED", NOW, MIN);
        Bike outside = inUse();
        outside.recordTelemetry(60, null, Bike.LOCKED, NOW, MIN);

        assertThat(unlocked.isLockedAtHub()).isFalse();
        assertThat(outside.isLockedAtHub()).isFalse();
    }

    @Requirement("PDP-38")
    @Test
    void startingATripForgetsTheLastReportedPosition() {
        Bike bike = new Bike("EB-001", BikeType.E_BIKE, BikeState.AVAILABLE, 80, residencias);
        bike.recordTelemetry(80, residencias, Bike.LOCKED, NOW, MIN);

        bike.startTrip();

        assertThat(bike.getState()).isEqualTo(BikeState.IN_USE);
        assertThat(bike.getHub()).isNull();
        assertThat(bike.isLockedAtHub()).isFalse();
    }

    @Requirement("PDP-38")
    @Test
    void endingATripParksTheBikeAvailableOrCharging() {
        Bike charged = inUse();
        charged.recordTelemetry(MIN, biblioteca, Bike.LOCKED, NOW, MIN);
        Bike low = inUse();
        low.recordTelemetry(MIN - 1, biblioteca, Bike.LOCKED, NOW, MIN);

        charged.endTripAt(biblioteca, MIN);
        low.endTripAt(biblioteca, MIN);

        assertThat(charged.getState()).isEqualTo(BikeState.AVAILABLE);
        assertThat(low.getState()).isEqualTo(BikeState.CHARGING);
        assertThat(low.getHub()).isSameAs(biblioteca);
    }

    private Bike inUse() {
        Bike bike = new Bike("EB-001", BikeType.E_BIKE, BikeState.AVAILABLE, 80, residencias);
        bike.startTrip();
        return bike;
    }
}
