package tqs.ua.pedalpoint.backend.bike;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import tqs.ua.pedalpoint.backend.hub.Hub;

/** Unit test of the maintenance transitions of an e-bike (US-25, US-26, R19). */
class BikeMaintenanceTest {

    private static final int MIN_BATTERY = 20;

    private static Bike bike(BikeState state, int battery) {
        return new Bike("EB-003", BikeType.E_BIKE, state, battery, new Hub("Biblioteca", 8));
    }

    @Requirement("PDP-62")
    @ParameterizedTest
    @EnumSource(value = BikeState.class, names = { "AVAILABLE", "CHARGING", "MAINTENANCE" })
    void aParkedEBikeGoesToMaintenance(BikeState state) {
        Bike bike = bike(state, 80);

        bike.startMaintenance();

        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);
    }

    @Requirement("PDP-62")
    @ParameterizedTest
    @EnumSource(value = BikeState.class, names = { "RESERVED", "IN_USE", "RETIRED" })
    void aReservedUsedOrRetiredEBikeCannotGoToMaintenance(BikeState state) {
        Bike bike = bike(state, 80);

        assertThatThrownBy(bike::startMaintenance).isInstanceOf(IllegalStateException.class);
        assertThat(bike.getState()).isEqualTo(state);
    }

    @Requirement("PDP-62")
    @ParameterizedTest(name = "battery {0}% -> {1}")
    @CsvSource({ "80, AVAILABLE", "20, AVAILABLE", "19, CHARGING", "0, CHARGING" })
    void leavingMaintenanceDependsOnTheBattery(int battery, BikeState expected) {
        Bike bike = bike(BikeState.MAINTENANCE, battery);

        bike.endMaintenance(MIN_BATTERY);

        assertThat(bike.getState()).isEqualTo(expected);
    }

    @Requirement("PDP-62")
    @ParameterizedTest
    @EnumSource(value = BikeState.class, names = { "RETIRED", "AVAILABLE", "CHARGING" })
    void endingMaintenanceDoesNotChangeAnEBikeThatIsNotInMaintenance(BikeState state) {
        Bike bike = bike(state, 5);

        bike.endMaintenance(MIN_BATTERY);

        assertThat(bike.getState()).isEqualTo(state);
    }

    @Requirement("PDP-62")
    @Test
    void anEBikeInMaintenanceDoesNotChangeStateWithTheBattery() {
        Bike bike = bike(BikeState.MAINTENANCE, 80);

        bike.recordTelemetry(5, bike.getHub(), Bike.LOCKED, java.time.Instant.now(), MIN_BATTERY);

        assertThat(bike.getState()).isEqualTo(BikeState.MAINTENANCE);
    }
}
