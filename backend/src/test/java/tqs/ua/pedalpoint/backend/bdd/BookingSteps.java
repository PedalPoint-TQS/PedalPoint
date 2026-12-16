package tqs.ua.pedalpoint.backend.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;

import io.cucumber.datatable.DataTable;
import io.cucumber.java.After;
import io.cucumber.java.AfterStep;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import tqs.ua.pedalpoint.backend.booking.Booking;
import tqs.ua.pedalpoint.backend.booking.BookingRepository;
import tqs.ua.pedalpoint.backend.booking.BookingService;
import tqs.ua.pedalpoint.backend.booking.BookingStatus;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.rules.UsageRuleValues;
import tqs.ua.pedalpoint.backend.rules.UsageRulesRepository;
import tqs.ua.pedalpoint.backend.rules.UsageRulesService;
import tqs.ua.pedalpoint.backend.security.JwtTokenService;
import tqs.ua.pedalpoint.backend.user.AppUser;
import tqs.ua.pedalpoint.backend.user.AppUserRepository;
import tqs.ua.pedalpoint.backend.user.Role;
import tqs.ua.pedalpoint.backend.user.UserProfile;

/**
 * Step definitions for features/us05_booking.feature (US-05, PDP-41) and the booking steps of us06_unlock.feature.
 * Bookings are made and cancelled through the API with the token of the user. The booking scheduler is off in the
 * scenarios: after every step the due bookings are processed, as the scheduler would do once the time is reached.
 */
public class BookingSteps {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String BOOKINGS = "/api/bookings";

    private final MockMvc mvc;
    private final HttpSteps http;
    private final RoleAccessSteps login;
    private final BookingService bookingService;
    private final BookingRepository bookingRepository;
    private final HubRepository hubRepository;
    private final UsageRulesService usageRules;
    private final UsageRulesRepository usageRulesRepository;
    private final AppUserRepository userRepository;
    private final JwtTokenService tokens;
    private final JdbcTemplate jdbc;

    private Long myBookingId;

    public BookingSteps(MockMvc mvc, HttpSteps http, RoleAccessSteps login, BookingService bookingService,
            BookingRepository bookingRepository, HubRepository hubRepository, UsageRulesService usageRules,
            UsageRulesRepository usageRulesRepository, AppUserRepository userRepository, JwtTokenService tokens,
            JdbcTemplate jdbc) {
        this.mvc = mvc;
        this.http = http;
        this.login = login;
        this.bookingService = bookingService;
        this.bookingRepository = bookingRepository;
        this.hubRepository = hubRepository;
        this.usageRules = usageRules;
        this.usageRulesRepository = usageRulesRepository;
        this.userRepository = userRepository;
        this.tokens = tokens;
        this.jdbc = jdbc;
    }

    /** Bookings refer to e-bikes and hubs, so they go before TripSteps.noTrips (5000) and the e-bikes (10000). */
    @Before(order = 4_000)
    public void noBookings() {
        bookingRepository.deleteAll();
    }

    /** The scenarios log in with the same accounts, so the accounts of earlier scenarios are removed. */
    @Before(value = "@PDP-41", order = 5_001)
    public void noAccounts() {
        userRepository.deleteAll();
    }

    /** The rules are shared by the whole application: the other features expect the configured values. */
    @After("@PDP-41")
    public void restoreConfiguredRules() {
        usageRulesRepository.deleteAll();
    }

    /** Plays the booking scheduler: what is due at the time of the scenario is done after every step. */
    @AfterStep("@US-05 or @US-06")
    public void processDueBookings() {
        bookingService.processDue();
    }

    // --- Given ---

    @Given("the usage rules in force are:")
    public void theUsageRulesInForceAre(DataTable table) {
        Map<String, String> rules = table.asMap();
        usageRules.update(new UsageRuleValues(
                minutes(rules.get("maxTripDuration")),
                number(rules.get("maxBookingAdvanceDays")),
                minutes(rules.get("bookingGraceMinutes")),
                number(rules.get("minBatteryToUse")),
                number(rules.get("maxActiveBookings"))));
    }

    @Given("I have a booking for an e-bike of type {string} at hub {string} from {string} to {string}")
    public void iHaveABooking(String type, String hub, String start, String end) throws Exception {
        MvcResult result = book(login.bearer(), type, hub, start, end);
        assertThat(result.getResponse().getStatus()).as(result.getResponse().getContentAsString()).isEqualTo(201);
        myBookingId = id(result);
    }

    @Given("{string} has a booking for an e-bike of type {string} at hub {string} from {string} to {string}")
    public void someoneHasABooking(String email, String type, String hub, String start, String end) throws Exception {
        MvcResult result = book(bearerOf(email), type, hub, start, end);
        assertThat(result.getResponse().getStatus()).as(result.getResponse().getContentAsString()).isEqualTo(201);
    }

    // --- When ---

    @When("I book an e-bike of type {string} at hub {string} from {string} to {string}")
    public void iBook(String type, String hub, String start, String end) throws Exception {
        MvcResult result = book(login.bearer(), type, hub, start, end);
        http.remember(result);
        if (result.getResponse().getStatus() == 201) {
            myBookingId = id(result);
        }
    }

    @When("I cancel my booking")
    public void iCancelMyBooking() throws Exception {
        assertThat(myBookingId).as("no booking was made in this scenario").isNotNull();
        http.remember(mvc.perform(delete(BOOKINGS + "/{id}", myBookingId)
                .header(HttpHeaders.AUTHORIZATION, login.bearer())).andReturn());
    }

    @When("I list my bookings")
    public void iListMyBookings() throws Exception {
        http.remember(mvc.perform(get(BOOKINGS).header(HttpHeaders.AUTHORIZATION, login.bearer())).andReturn());
    }

    // --- Then ---

    @Then("the booking is confirmed")
    public void theBookingIsConfirmed() throws Exception {
        assertThat(http.status()).as(http.body()).isEqualTo(201);
        assertThat(JsonPath.<String>read(http.body(), "$.status")).isEqualTo(BookingStatus.CONFIRMED.name());
    }

    @Then("the booking is rejected")
    public void theBookingIsRejected() {
        assertThat(http.status()).isBetween(400, 499);
    }

    @Then("the booking is rejected with the message {string}")
    public void theBookingIsRejectedWithTheMessage(String message) throws Exception {
        assertThat(http.status()).isBetween(400, 499);
        assertThat(JsonPath.<String>read(http.body(), "$.detail")).isEqualTo(message);
    }

    @Then("no e-bike is assigned to my booking yet")
    public void noEBikeIsAssignedToMyBookingYet() {
        assertThat(assignedBikeOfMyBooking()).isNull();
    }

    @Then("the e-bike {string} is assigned to my booking")
    public void theEBikeIsAssignedToMyBooking(String code) {
        assertThat(assignedBikeOfMyBooking()).isEqualTo(code);
    }

    @Then("my booking has status {string}")
    public void myBookingHasStatus(String status) {
        assertThat(myBooking().getStatus()).isEqualTo(BookingStatus.valueOf(status));
    }

    @Then("only my booking from {string} to {string} is listed")
    public void onlyMyBookingIsListed(String start, String end) throws Exception {
        assertThat(http.status()).isEqualTo(200);
        List<String> starts = JsonPath.read(http.body(), "$[*].startAt");
        List<String> ends = JsonPath.read(http.body(), "$[*].endAt");
        assertThat(starts).hasSize(1);
        assertThat(Instant.parse(starts.get(0))).isEqualTo(instant(start));
        assertThat(Instant.parse(ends.get(0))).isEqualTo(instant(end));
    }

    /** US-28 (R28): the deadline comes from the grace period kept by the booking when it was created. */
    @Then("the e-bike of the booking of {string} can be picked up until {string}")
    public void theEBikeOfTheBookingCanBePickedUpUntil(String email, String time) {
        assertThat(bookingRepository.findByUserEmailOrderByStartAtAsc(email)).singleElement()
                .satisfies(booking -> assertThat(booking.pickUpDeadline()).isEqualTo(instant(time)));
    }

    // --- helpers ---

    private MvcResult book(String bearer, String type, String hubName, String start, String end) throws Exception {
        Long hubId = hubRepository.findByName(hubName).orElseThrow().getId();
        String body = """
                {"hubId": %d, "bikeType": "%s", "startAt": "%s", "endAt": "%s"}"""
                .formatted(hubId, type, instant(start), instant(end));
        return mvc.perform(post(BOOKINGS).header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
    }

    private Booking myBooking() {
        assertThat(myBookingId).as("no booking was made in this scenario").isNotNull();
        return bookingRepository.findById(myBookingId).orElseThrow();
    }

    /** Code of the e-bike assigned to my booking, or null; read with SQL, as the e-bike is a lazy association. */
    private String assignedBikeOfMyBooking() {
        assertThat(myBookingId).as("no booking was made in this scenario").isNotNull();
        return jdbc.queryForObject("SELECT b.code FROM booking k LEFT JOIN bike b ON b.id = k.assigned_bike_id "
                + "WHERE k.id = ?", String.class, myBookingId);
    }

    /** A token for another user; the booking API only needs the email in the token, not a stored account. */
    private String bearerOf(String email) {
        AppUser user = new AppUser(email, "unused", Role.USER, UserProfile.STUDENT);
        return "Bearer " + tokens.issueToken(user).accessToken();
    }

    private static Long id(MvcResult result) throws Exception {
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    private static Instant instant(String time) {
        return LocalDateTime.parse(time, TIME).toInstant(ZoneOffset.UTC);
    }

    /** "2 hours" or "10 minutes" in minutes. */
    private static int minutes(String value) {
        int amount = number(value);
        return value.contains("hour") ? amount * 60 : amount;
    }

    /** The number at the start of "7 days", "20%" or "1". */
    private static int number(String value) {
        return Integer.parseInt(value.trim().split("[^0-9]")[0]);
    }
}
