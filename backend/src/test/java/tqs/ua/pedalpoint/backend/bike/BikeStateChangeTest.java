package tqs.ua.pedalpoint.backend.bike;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import tqs.ua.pedalpoint.backend.hub.Hub;

/** Every change of state of an e-bike is recorded once, with the old and the new state (PDP-459). */
class BikeStateChangeTest {

    private static final Instant NOW = Instant.parse("2026-12-12T09:00:00Z");
    private static final int MIN = 20;

    private final Hub hub = new Hub("Residências", 20);

    @Requirement("PDP-459")
    @ParameterizedTest
    @EnumSource(BikeState.class)
    void aNewEBikeHasItsFirstStateAsStartingPoint(BikeState state) {
        Bike bike = new Bike("EB-001", BikeType.E_BIKE, state, 80, state == BikeState.IN_USE ? null : hub);

        assertThat(bike.stateChanges()).singleElement()
                .satisfies(change -> {
                    assertThat(change.getBike()).isSameAs(bike);
                    assertThat(change.getOldState()).isNull();
                    assertThat(change.getNewState()).isEqualTo(state);
                });
    }

    @Requirement("PDP-459")
    @Test
    void bookingAndTripChangesAreRecordedInOrder() {
        Bike bike = bike(BikeState.AVAILABLE, 15);

        bike.reserve();
        bike.release();
        bike.startTrip();
        bike.endTripAt(hub, MIN);

        assertThat(bike.stateChanges()).extracting(BikeStateChange::getOldState, BikeStateChange::getNewState)
                .containsExactly(
                        tuple(null, BikeState.AVAILABLE),
                        tuple(BikeState.AVAILABLE, BikeState.RESERVED),
                        tuple(BikeState.RESERVED, BikeState.AVAILABLE),
                        tuple(BikeState.AVAILABLE, BikeState.IN_USE),
                        tuple(BikeState.IN_USE, BikeState.CHARGING));
    }

    @Requirement("PDP-459")
    @Test
    void telemetryRecordsOnlyTheChargingChangesNotEveryReading() {
        Bike bike = bike(BikeState.AVAILABLE, 30);

        bike.recordTelemetry(19, hub, Bike.LOCKED, NOW, MIN);
        bike.recordTelemetry(18, hub, Bike.LOCKED, NOW, MIN);
        bike.recordTelemetry(20, hub, Bike.LOCKED, NOW, MIN);
        bike.recordTelemetry(21, hub, Bike.LOCKED, NOW, MIN);

        assertThat(bike.stateChanges()).extracting(BikeStateChange::getOldState, BikeStateChange::getNewState)
                .containsExactly(
                        tuple(null, BikeState.AVAILABLE),
                        tuple(BikeState.AVAILABLE, BikeState.CHARGING),
                        tuple(BikeState.CHARGING, BikeState.AVAILABLE));
    }

    @Requirement("PDP-459")
    @Test
    void maintenanceAndRetirementChangesAreRecorded() {
        Bike bike = bike(BikeState.AVAILABLE, 80);

        bike.startMaintenance();
        bike.endMaintenance(MIN);
        bike.retire();
        bike.reactivate(MIN, false);

        assertThat(bike.stateChanges()).extracting(BikeStateChange::getOldState, BikeStateChange::getNewState)
                .containsExactly(
                        tuple(null, BikeState.AVAILABLE),
                        tuple(BikeState.AVAILABLE, BikeState.MAINTENANCE),
                        tuple(BikeState.MAINTENANCE, BikeState.AVAILABLE),
                        tuple(BikeState.AVAILABLE, BikeState.RETIRED),
                        tuple(BikeState.RETIRED, BikeState.AVAILABLE));
    }

    @Requirement("PDP-459")
    @Test
    void reactivatingWithAnOpenTicketIsOneChangeStraightToMaintenance() {
        Bike bike = bike(BikeState.RETIRED, 80);

        bike.reactivate(MIN, true);

        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);
        assertThat(bike.stateChanges()).extracting(BikeStateChange::getOldState, BikeStateChange::getNewState)
                .containsExactly(
                        tuple(null, BikeState.RETIRED),
                        tuple(BikeState.RETIRED, BikeState.MAINTENANCE));
    }

    @Requirement("PDP-459")
    @Test
    void reactivatingWithoutATicketBelowTheMinimumGoesToCharging() {
        Bike bike = bike(BikeState.RETIRED, 19);

        bike.reactivate(MIN, false);

        assertThat(bike.stateChanges()).last()
                .extracting(BikeStateChange::getOldState, BikeStateChange::getNewState)
                .containsExactly(BikeState.RETIRED, BikeState.CHARGING);
    }

    @Requirement("PDP-459")
    @Test
    void transitionsThatKeepTheStateRecordNothing() {
        Bike available = bike(BikeState.AVAILABLE, 80);
        available.release();
        available.endMaintenance(MIN);
        Bike maintenance = bike(BikeState.MAINTENANCE, 80);
        maintenance.startMaintenance();
        Bike inUse = new Bike("EB-002", BikeType.E_BIKE, BikeState.IN_USE, 10, null);
        inUse.recordTelemetry(5, null, null, NOW, MIN);

        assertThat(available.stateChanges()).hasSize(1);
        assertThat(maintenance.stateChanges()).hasSize(1);
        assertThat(inUse.stateChanges()).hasSize(1);
    }

    @Requirement("PDP-459")
    @Test
    void aRejectedTransitionRecordsNothing() {
        Bike charging = bike(BikeState.CHARGING, 10);
        Bike reserved = bike(BikeState.RESERVED, 80);

        assertThatThrownBy(charging::reserve).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(reserved::startMaintenance).isInstanceOf(IllegalStateException.class);

        assertThat(charging.stateChanges()).hasSize(1);
        assertThat(reserved.stateChanges()).hasSize(1);
    }

    @Requirement("PDP-459")
    @Test
    void theTimeIsSetOnceWhenTheChangeIsPersisted() {
        Bike bike = bike(BikeState.AVAILABLE, 80);
        BikeStateChange change = bike.stateChanges().get(0);
        BikeStateChangeListener listener = new BikeStateChangeListener(Clock.fixed(NOW, ZoneOffset.UTC));

        listener.stamp(change);
        change.stamp(NOW.plusSeconds(60));

        assertThat(change.getChangedAt()).isEqualTo(NOW);
    }

    private Bike bike(BikeState state, int battery) {
        return new Bike("EB-001", BikeType.E_BIKE, state, battery, hub);
    }
}
