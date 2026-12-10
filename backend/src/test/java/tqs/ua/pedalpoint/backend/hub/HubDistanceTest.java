package tqs.ua.pedalpoint.backend.hub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.Test;

class HubDistanceTest {

    @Requirement("PDP-38")
    @Test
    void distanceBetweenTwoHubsInMetres() {
        Hub a = new Hub("A", 10, 40.6280, -8.6550);
        Hub b = new Hub("B", 10, 40.6370, -8.6550);

        // 0.009 degrees of latitude are about 1 km
        assertThat(a.distanceTo(b)).isCloseTo(1000.8, within(1.0));
        assertThat(b.distanceTo(a)).isCloseTo(a.distanceTo(b), within(0.001));
        assertThat(a.distanceTo(a)).isZero();
    }

    @Requirement("PDP-38")
    @Test
    void aHubHasALocationOnlyWithBothCoordinates() {
        assertThat(new Hub("A", 10, 40.6, -8.6).hasLocation()).isTrue();
        assertThat(new Hub("B", 10).hasLocation()).isFalse();
        assertThat(new Hub("C", 10, 40.6, null).hasLocation()).isFalse();
    }
}
