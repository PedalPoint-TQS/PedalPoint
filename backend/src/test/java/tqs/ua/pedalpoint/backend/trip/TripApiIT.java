package tqs.ua.pedalpoint.backend.trip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import tqs.ua.pedalpoint.backend.TestcontainersConfiguration;
import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeType;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.payment.ChargeRepository;
import tqs.ua.pedalpoint.backend.security.JwtTokenService;
import tqs.ua.pedalpoint.backend.telemetry.TelemetryHandler;
import tqs.ua.pedalpoint.backend.telemetry.TelemetryMessage;
import tqs.ua.pedalpoint.backend.user.AppUser;
import tqs.ua.pedalpoint.backend.user.Role;
import tqs.ua.pedalpoint.backend.user.UserProfile;

/**
 * Integration test: full app + real PostgreSQL (Testcontainers), so the trip table (V8 migration), the e-bike
 * position (V7), the security of /api/trips and the problem responses are checked together. Telemetry is fed to
 * the {@link TelemetryHandler}, as the MQTT adapter does. The rules are covered by TripServiceTest and the
 * Cucumber scenarios (us06_unlock.feature, us07_end_trip.feature).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class TripApiIT {

    private static final String TIAGO = "trip-tiago@ua.pt";
    private static final String BEATRIZ = "trip-beatriz@ua.pt";

    private final MockMvc mvc;
    private final TripRepository tripRepository;
    private final BikeRepository bikeRepository;
    private final HubRepository hubRepository;
    private final JwtTokenService tokens;
    private final TelemetryHandler telemetry;
    private final ChargeRepository chargeRepository;

    private Hub start;
    private Hub small;
    private Hub near;

    TripApiIT(MockMvc mvc, TripRepository tripRepository, BikeRepository bikeRepository, HubRepository hubRepository,
            JwtTokenService tokens, TelemetryHandler telemetry, ChargeRepository chargeRepository) {
        this.mvc = mvc;
        this.tripRepository = tripRepository;
        this.bikeRepository = bikeRepository;
        this.hubRepository = hubRepository;
        this.tokens = tokens;
        this.telemetry = telemetry;
        this.chargeRepository = chargeRepository;
    }

    @BeforeEach
    void hubs() {
        // far from the seed hubs, so the nearest hub with free docks is always one of these
        start = hubRepository.save(new Hub("Trip IT start", 10, 41.0000, -8.0000));
        small = hubRepository.save(new Hub("Trip IT small", 1, 41.0100, -8.0000));
        near = hubRepository.save(new Hub("Trip IT near", 5, 41.0110, -8.0000));
    }

    @AfterEach
    void cleanUp() {
        // charges refer to trips
        chargeRepository.deleteAll();
        tripRepository.deleteAll();
        bikeRepository.findAll().stream()
                .filter(bike -> bike.getCode().startsWith("IT-"))
                .forEach(bikeRepository::delete);
        hubRepository.deleteAll(java.util.List.of(start, small, near));
    }

    @Requirement("PDP-38")
    @Test
    void aTripNeedsAToken() throws Exception {
        bike("IT-001", BikeState.AVAILABLE, 80, start);

        mvc.perform(post("/api/trips").contentType(MediaType.APPLICATION_JSON).content(body("IT-001")))
                .andExpect(status().isUnauthorized());
    }

    @Requirement("PDP-38")
    @Test
    void unlockingStartsATripAndTheBikeLeavesTheHub() throws Exception {
        bike("IT-001", BikeState.AVAILABLE, 80, start);

        unlock(TIAGO, "IT-001")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bikeCode").value("IT-001"))
                .andExpect(jsonPath("$.startHub").value("Trip IT start"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.endHub").isEmpty());

        Bike bike = bikeRepository.findByCode("IT-001").orElseThrow();
        assertThat(bike.getState()).isEqualTo(BikeState.IN_USE);
        assertThat(bike.getHub()).isNull();
        assertThat(tripRepository.countByUserEmailAndStatus(TIAGO, TripStatus.ACTIVE)).isEqualTo(1);
    }

    @Requirement("PDP-38")
    @Test
    void aRejectedUnlockIsAConflictWithTheReason() throws Exception {
        bike("IT-001", BikeState.CHARGING, 15, start);

        unlock(TIAGO, "IT-001")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("This e-bike is charging"));
    }

    @Requirement("PDP-38")
    @Test
    void anUnknownBikeIsNotFoundAndABlankCodeIsABadRequest() throws Exception {
        unlock(TIAGO, "IT-999").andExpect(status().isNotFound());
        unlock(TIAGO, " ").andExpect(status().isBadRequest());
    }

    @Requirement("PDP-38")
    @Test
    void theTripEndsWhenTheBikeIsLockedAtAHub() throws Exception {
        long tripId = startTrip(TIAGO, "IT-001");
        telemetry.onTelemetry(new TelemetryMessage("IT-001", 15, "Trip IT near", "LOCKED", null));

        end(TIAGO, tripId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.endHub").value("Trip IT near"))
                .andExpect(jsonPath("$.status").value("ENDED"));

        Bike bike = bikeRepository.findByCode("IT-001").orElseThrow();
        assertThat(bike.getState()).isEqualTo(BikeState.CHARGING);
        assertThat(bike.getHub().getId()).isEqualTo(near.getId());
    }

    @Requirement("PDP-38")
    @Test
    void aFullHubIsAConflictThatSuggestsTheNearestHub() throws Exception {
        bike("IT-050", BikeState.AVAILABLE, 90, small);
        long tripId = startTrip(TIAGO, "IT-001");
        telemetry.onTelemetry(new TelemetryMessage("IT-001", 60, "Trip IT small", "LOCKED", null));

        end(TIAGO, tripId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("This hub is full"))
                .andExpect(jsonPath("$.suggestedHub").value("Trip IT near"));
        assertThat(tripRepository.findById(tripId).orElseThrow().isActive()).isTrue();
    }

    @Requirement("PDP-38")
    @Test
    void aBikeThatIsNotLockedDoesNotEndTheTrip() throws Exception {
        long tripId = startTrip(TIAGO, "IT-001");
        telemetry.onTelemetry(new TelemetryMessage("IT-001", 60, "Trip IT near", "UNLOCKED", null));

        end(TIAGO, tripId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Lock the e-bike at a hub to end the trip"));
    }

    @Requirement("PDP-38")
    @Test
    void aUserCannotEndTheTripOfAnotherUser() throws Exception {
        long tripId = startTrip(BEATRIZ, "IT-002");

        end(TIAGO, tripId).andExpect(status().isForbidden());
        end(TIAGO, 999_999L).andExpect(status().isNotFound());
    }

    // --- PDP-48: GET /api/trips ---

    @Requirement("PDP-48")
    @Test
    void myTripsNeedAToken() throws Exception {
        mvc.perform(get("/api/trips")).andExpect(status().isUnauthorized());
    }

    @Requirement("PDP-48")
    @Test
    void myTripsListOnlyMineWithTheActiveTripFirstThenTheMostRecentlyEnded() throws Exception {
        Instant now = Instant.parse("2026-12-07T12:00:00Z");
        endedTrip(TIAGO, "IT-010", now.minusSeconds(7200), now.minusSeconds(6600));
        endedTrip(TIAGO, "IT-011", now.minusSeconds(3600), now.minusSeconds(3000));
        endedTrip(BEATRIZ, "IT-020", now.minusSeconds(1800), now.minusSeconds(1200));
        startTrip(TIAGO, "IT-012");

        mvc.perform(get("/api/trips").header(HttpHeaders.AUTHORIZATION, bearer(TIAGO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[*].bikeCode", contains("IT-012", "IT-011", "IT-010")))
                .andExpect(jsonPath("$[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$[0].endedAt").isEmpty())
                .andExpect(jsonPath("$[1].status").value("ENDED"))
                .andExpect(jsonPath("$[1].startHub").value("Trip IT start"))
                .andExpect(jsonPath("$[1].endHub").value("Trip IT near"))
                .andExpect(jsonPath("$[1].startedAt").value("2026-12-07T11:00:00Z"))
                .andExpect(jsonPath("$[1].endedAt").value("2026-12-07T11:10:00Z"));
    }

    @Requirement("PDP-48")
    @Test
    void aUserWithoutTripsGetsAnEmptyList() throws Exception {
        endedTrip(BEATRIZ, "IT-020", Instant.parse("2026-12-07T09:00:00Z"), Instant.parse("2026-12-07T09:30:00Z"));

        mvc.perform(get("/api/trips").header(HttpHeaders.AUTHORIZATION, bearer(TIAGO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Requirement("PDP-48")
    @Test
    void myTripsAreLoadedWithTheirBikeAndHubsInOneQuery() {
        endedTrip(TIAGO, "IT-010", Instant.parse("2026-12-07T09:00:00Z"), Instant.parse("2026-12-07T09:30:00Z"));

        // outside a transaction the entities are detached: a lazy association not fetched by the query would throw
        Trip trip = tripRepository.findByUserEmail(TIAGO).get(0);

        assertThat(trip.getBike().getCode()).isEqualTo("IT-010");
        assertThat(trip.getStartHub().getName()).isEqualTo("Trip IT start");
        assertThat(trip.getEndHub().getName()).isEqualTo("Trip IT near");
    }

    /** An ended trip saved directly, from the start hub to the near hub, with fixed times. */
    private void endedTrip(String email, String code, Instant startedAt, Instant endedAt) {
        Bike bike = bikeRepository.save(new Bike(code, BikeType.E_BIKE, BikeState.AVAILABLE, 80, near));
        Trip trip = new Trip(email, bike, start, startedAt);
        trip.end(near, endedAt);
        tripRepository.save(trip);
    }

    private long startTrip(String email, String code) throws Exception {
        bike(code, BikeState.AVAILABLE, 80, start);
        String response = unlock(email, code).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    private ResultActions unlock(String email, String code) throws Exception {
        return mvc.perform(post("/api/trips").header(HttpHeaders.AUTHORIZATION, bearer(email))
                .contentType(MediaType.APPLICATION_JSON).content(body(code)));
    }

    private ResultActions end(String email, long tripId) throws Exception {
        return mvc.perform(post("/api/trips/{id}/end", tripId).header(HttpHeaders.AUTHORIZATION, bearer(email)));
    }

    private String bearer(String email) {
        AppUser user = new AppUser(email, "unused", Role.USER, UserProfile.STUDENT);
        return "Bearer " + tokens.issueToken(user).accessToken();
    }

    private void bike(String code, BikeState state, int battery, Hub hub) {
        bikeRepository.save(new Bike(code, BikeType.E_BIKE, state, battery, hub));
    }

    private static String body(String code) {
        return "{\"bikeCode\": \"" + code + "\"}";
    }
}
