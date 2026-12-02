package tqs.ua.pedalpoint.backend.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import io.cucumber.datatable.DataTable;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeType;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.security.JwtTokenService;
import tqs.ua.pedalpoint.backend.trip.TripRepository;
import tqs.ua.pedalpoint.backend.trip.TripStatus;
import tqs.ua.pedalpoint.backend.user.AppUser;
import tqs.ua.pedalpoint.backend.user.AppUserRepository;
import tqs.ua.pedalpoint.backend.user.Role;
import tqs.ua.pedalpoint.backend.user.UserProfile;

/**
 * Step definitions for features/us06_unlock.feature (US-06) and features/us07_end_trip.feature (US-07).
 * Trips are started and ended through the API (POST /api/trips and POST /api/trips/{id}/end) with the token of the
 * logged-in user; the position of the e-bike comes from telemetry published through Mosquitto (TelemetrySteps).
 */
public class TripSteps {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    /** Hub of the Background of us06_unlock.feature, where e-bikes of the Given steps are parked. */
    private static final String DEFAULT_HUB = "Residências";

    private final MockMvc mvc;
    private final HttpSteps http;
    private final RoleAccessSteps login;
    private final ScenarioClock clock;
    private final TripRepository tripRepository;
    private final BikeRepository bikeRepository;
    private final HubRepository hubRepository;
    private final AppUserRepository userRepository;
    private final JwtTokenService tokens;
    private final JdbcTemplate jdbc;

    private Long myTripId;
    private final Map<String, Long> tripsOfOthers = new HashMap<>();

    public TripSteps(MockMvc mvc, HttpSteps http, RoleAccessSteps login, ScenarioClock clock,
            TripRepository tripRepository, BikeRepository bikeRepository, HubRepository hubRepository,
            AppUserRepository userRepository, JwtTokenService tokens, JdbcTemplate jdbc) {
        this.mvc = mvc;
        this.http = http;
        this.login = login;
        this.clock = clock;
        this.tripRepository = tripRepository;
        this.bikeRepository = bikeRepository;
        this.hubRepository = hubRepository;
        this.userRepository = userRepository;
        this.tokens = tokens;
        this.jdbc = jdbc;
    }

    /**
     * Runs before every scenario and before AvailableBikesSteps.cleanFleet (order 10000): trips refer to e-bikes, so
     * they are deleted first. The clock goes back to the real time.
     */
    @Before(order = 5_000)
    public void noTrips() {
        tripRepository.deleteAll();
        clock.reset();
    }

    /** The scenarios log in with the same accounts, so the accounts of earlier scenarios are removed. */
    @Before(value = "@PDP-38", order = 5_001)
    public void noAccounts() {
        userRepository.deleteAll();
    }

    // --- Given ---

    @Given("the time is {string}")
    public void theTimeIs(String time) {
        clock.set(instant(time));
    }

    @Given("the hubs are:")
    public void theHubsAre(DataTable table) {
        for (Map<String, String> row : table.asMaps()) {
            String name = row.get("name");
            int capacity = Integer.parseInt(row.get("capacity"));
            double latitude = Double.parseDouble(row.get("latitude"));
            double longitude = Double.parseDouble(row.get("longitude"));
            if (hubRepository.findByName(name).isPresent()) {
                jdbc.update("UPDATE hub SET capacity = ?, latitude = ?, longitude = ? WHERE name = ?",
                        capacity, latitude, longitude, name);
            } else {
                hubRepository.save(new Hub(name, capacity, latitude, longitude));
            }
        }
    }

    @Given("the hub {string} has {int} parked e-bikes")
    public void theHubHasParkedEBikes(String hubName, int count) {
        Hub hub = hubRepository.findByName(hubName).orElseThrow();
        for (int i = 1; i <= count; i++) {
            bikeRepository.save(new Bike("PK-" + hub.getId() + "-" + i, BikeType.E_BIKE, BikeState.AVAILABLE, 100, hub));
        }
    }

    @Given("I have an active trip on the e-bike {string}")
    public void iHaveAnActiveTripOn(String code) throws Exception {
        iHaveAnActiveTripThatStartedAtHub(code, DEFAULT_HUB);
    }

    @Given("I have an active trip on the e-bike {string} that started at hub {string}")
    public void iHaveAnActiveTripThatStartedAtHub(String code, String hubName) throws Exception {
        myTripId = startTrip(login.bearer(), code, hubName);
    }

    @Given("{string} has an active trip on the e-bike {string}")
    public void someoneHasAnActiveTripOn(String email, String code) throws Exception {
        tripsOfOthers.put(email, startTrip(bearerOf(email), code, DEFAULT_HUB));
    }

    // --- When ---

    @When("I unlock the e-bike {string}")
    public void iUnlockTheEBike(String code) throws Exception {
        http.remember(mvc.perform(post("/api/trips").header(HttpHeaders.AUTHORIZATION, login.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(startBody(code))).andReturn());
    }

    @When("I end my trip")
    public void iEndMyTrip() throws Exception {
        assertThat(myTripId).as("no trip was started in this scenario").isNotNull();
        endTrip(myTripId);
    }

    @When("I end the trip of {string}")
    public void iEndTheTripOf(String email) throws Exception {
        endTrip(tripsOfOthers.get(email));
    }

    // --- Then ---

    @Then("a trip starts at hub {string} at {string}")
    public void aTripStartsAtHubAt(String hubName, String time) throws Exception {
        assertThat(http.status()).isEqualTo(201);
        assertThat(field("$.startHub")).isEqualTo(hubName);
        assertThat(Instant.parse(field("$.startedAt"))).isEqualTo(instant(time));
        assertThat(field("$.status")).isEqualTo(TripStatus.ACTIVE.name());
    }

    @Then("the unlock is rejected with the message {string}")
    public void theUnlockIsRejectedWithTheMessage(String message) throws Exception {
        assertThat(http.status()).isEqualTo(409);
        assertThat(field("$.detail")).isEqualTo(message);
    }

    @Then("the trip ends at hub {string} at {string}")
    public void theTripEndsAtHubAt(String hubName, String time) throws Exception {
        assertThat(http.status()).isEqualTo(200);
        assertThat(field("$.endHub")).isEqualTo(hubName);
        assertThat(Instant.parse(field("$.endedAt"))).isEqualTo(instant(time));
        assertThat(field("$.status")).isEqualTo(TripStatus.ENDED.name());
    }

    @Then("the end of the trip is rejected with the message {string}")
    public void theEndOfTheTripIsRejectedWithTheMessage(String message) throws Exception {
        assertThat(http.status()).isEqualTo(409);
        assertThat(field("$.detail")).isEqualTo(message);
    }

    @Then("the hub {string} is suggested")
    public void theHubIsSuggested(String hubName) throws Exception {
        assertThat(field("$.suggestedHub")).isEqualTo(hubName);
    }

    @Then("my trip is still active")
    public void myTripIsStillActive() {
        assertThat(tripRepository.findById(myTripId).orElseThrow().getStatus()).isEqualTo(TripStatus.ACTIVE);
    }

    @Then("the e-bike {string} has state {string} at hub {string}")
    public void theEBikeHasStateAtHub(String code, String state, String hubName) {
        Bike bike = bikeRepository.findByCode(code).orElseThrow();
        assertThat(bike.getState()).isEqualTo(BikeState.valueOf(state));
        assertThat(bike.getHub()).as("the e-bike is parked").isNotNull();
        assertThat(bike.getHub().getId()).isEqualTo(hubRepository.findByName(hubName).orElseThrow().getId());
    }

    // --- helpers ---

    /** Parks the e-bike at the hub (AVAILABLE, 80%) and unlocks it through the API; returns the trip id. */
    private Long startTrip(String bearer, String code, String hubName) throws Exception {
        Hub hub = hubRepository.findByName(hubName).orElseThrow();
        bikeRepository.findByCode(code).ifPresent(bikeRepository::delete);
        bikeRepository.save(new Bike(code, BikeType.E_BIKE, BikeState.AVAILABLE, 80, hub));
        String response = mvc.perform(post("/api/trips").header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON).content(startBody(code)))
                .andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(response, "$.id");
        return id.longValue();
    }

    private void endTrip(Long tripId) throws Exception {
        http.remember(mvc.perform(post("/api/trips/{id}/end", tripId)
                .header(HttpHeaders.AUTHORIZATION, login.bearer())).andReturn());
    }

    /** A token for another user; the trip API only needs the email in the token, not a stored account. */
    private String bearerOf(String email) {
        AppUser user = new AppUser(email, "unused", Role.USER, UserProfile.STUDENT);
        return "Bearer " + tokens.issueToken(user).accessToken();
    }

    private String field(String path) throws Exception {
        Object value = JsonPath.read(http.body(), path);
        return value == null ? null : value.toString();
    }

    private static String startBody(String code) {
        return "{\"bikeCode\": \"" + code + "\"}";
    }

    private static Instant instant(String time) {
        return LocalDateTime.parse(time, TIME).toInstant(ZoneOffset.UTC);
    }
}
