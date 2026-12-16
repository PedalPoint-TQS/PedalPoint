package tqs.ua.pedalpoint.backend.demo;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.password.PasswordEncoder;

import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.trip.TripRepository;
import tqs.ua.pedalpoint.backend.user.AppUserRepository;

class DemoDataServiceTest {

    private final HubRepository hubs = mock(HubRepository.class);
    private final BikeRepository bikes = mock(BikeRepository.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final TripRepository trips = mock(TripRepository.class);

    private DemoDataService serviceWith(String password) {
        return new DemoDataService(new DemoProperties(true, password, 50), hubs, bikes, users, trips,
                mock(PasswordEncoder.class), Clock.systemUTC());
    }

    @Requirement("PDP-53")
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"short", "x1234567890123456789012345678901234567890123456789012345678901234567890123"})
    void refusesAMissingOrInvalidPasswordBeforeTouchingTheData(String password) {
        DemoDataService service = serviceWith(password);

        assertThatThrownBy(service::seed)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PEDALPOINT_DEMO_PASSWORD");
        verifyNoInteractions(hubs, bikes, users, trips);
    }

    @Requirement("PDP-53")
    @Test
    void acceptsAPasswordOfTheMinimumLengthUpToTheFirstRepositoryCall() {
        DemoDataService service = serviceWith("12345678");

        // the mocked repositories return nothing for the Flyway hubs: the failure is past the password check
        assertThatThrownBy(service::seed).isNotInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("PEDALPOINT_DEMO_PASSWORD");
    }
}
