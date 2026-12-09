package tqs.ua.pedalpoint.backend.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import io.cucumber.datatable.DataTable;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import tqs.ua.pedalpoint.backend.payment.ChargeRepository;
import tqs.ua.pedalpoint.backend.payment.PaymentProperties;
import tqs.ua.pedalpoint.backend.payment.SimulatedPaymentAdapter;
import tqs.ua.pedalpoint.backend.user.AppUserRepository;

/**
 * Step definitions for features/us39_deposit.feature (US-39) and features/us12_overtime.feature (US-12), PDP-63.
 * Trips go through the API (TripSteps); the charges are read through GET /api/me/charges with the token of the
 * logged-in user. The simulated payment gateway declines the next payment when a scenario refuses the card.
 */
public class PaymentSteps {

    /** E-bike and hubs of the trips started by "I started a trip ... minutes ago". */
    private static final String BIKE = "EB-001";
    private static final String START_HUB = "Residências";
    private static final String END_HUB = "Biblioteca";

    private final MockMvc mvc;
    private final HttpSteps http;
    private final RoleAccessSteps login;
    private final TripSteps trips;
    private final TelemetrySteps telemetry;
    private final ScenarioClock clock;
    private final ChargeRepository chargeRepository;
    private final AppUserRepository userRepository;
    private final SimulatedPaymentAdapter gateway;
    private final PaymentProperties properties;

    public PaymentSteps(MockMvc mvc, HttpSteps http, RoleAccessSteps login, TripSteps trips, TelemetrySteps telemetry,
            ScenarioClock clock, ChargeRepository chargeRepository, AppUserRepository userRepository,
            SimulatedPaymentAdapter gateway, PaymentProperties properties) {
        this.mvc = mvc;
        this.http = http;
        this.login = login;
        this.trips = trips;
        this.telemetry = telemetry;
        this.clock = clock;
        this.chargeRepository = chargeRepository;
        this.userRepository = userRepository;
        this.gateway = gateway;
        this.properties = properties;
    }

    /** Charges refer to trips, so they go before TripSteps.noTrips (5000); every scenario starts with a working card. */
    @Before(order = 4_500)
    public void noCharges() {
        chargeRepository.deleteAll();
        gateway.reset();
    }

    /** The scenarios log in with the same accounts, so the accounts of earlier scenarios are removed. */
    @Before(value = "@PDP-63", order = 5_001)
    public void noAccounts() {
        userRepository.deleteAll();
    }

    // --- Given ---

    @Given("the deposit is {bigdecimal}")
    public void theDepositIs(BigDecimal deposit) {
        assertThat(properties.deposit()).as("configured deposit").isEqualByComparingTo(deposit);
    }

    @Given("the rules allow {int} minutes per trip and overtime costs {bigdecimal} per minute")
    public void theRulesAllowMinutesPerTrip(int minutes, BigDecimal price) {
        assertThat(properties.includedMinutes()).as("configured included minutes").isEqualTo(minutes);
        assertThat(properties.overtimePerMinute()).as("configured price per minute").isEqualByComparingTo(price);
    }

    @Given("the payment gateway refuses my card")
    public void thePaymentGatewayRefusesMyCard() {
        gateway.declineNextPayment();
    }

    /**
     * Unlocks EB-001 at Residências the given minutes before the current time, locks it at Biblioteca and brings the
     * clock back, so that "I end the trip" ends it now.
     */
    @Given("I started a trip {int} minutes ago")
    public void iStartedATripMinutesAgo(int minutes) throws Exception {
        Instant now = clock.instant();
        clock.set(now.minus(Duration.ofMinutes(minutes)));
        trips.iHaveAnActiveTripThatStartedAtHub(BIKE, START_HUB);
        telemetry.publishFor(BIKE, Map.of("battery", "60", "hub", END_HUB, "lock", "LOCKED", "faultCode", ""));
        clock.set(now);
    }

    // --- When ---

    @When("I end the trip")
    public void iEndTheTrip() throws Exception {
        trips.iEndMyTrip();
        assertThat(http.status()).as("the trip ends").isEqualTo(200);
    }

    @When("I list my charges")
    public void iListMyCharges() throws Exception {
        http.remember(mvc.perform(get("/api/me/charges").header(HttpHeaders.AUTHORIZATION, login.bearer()))
                .andReturn());
    }

    // --- Then ---

    @Then("my charges are:")
    public void myChargesAre(DataTable table) throws Exception {
        assertThat(myCharges()).containsExactlyInAnyOrderElementsOf(rows(table));
    }

    @Then("my charges include:")
    public void myChargesInclude(DataTable table) throws Exception {
        assertThat(myCharges()).containsAll(rows(table));
    }

    @Then("a charge of {bigdecimal} for {int} minutes of overtime is recorded")
    public void aChargeForMinutesOfOvertimeIsRecorded(BigDecimal amount, int minutes) throws Exception {
        String body = charges();
        List<Map<String, Object>> overtime = JsonPath.read(body, "$[?(@.type == 'OVERTIME')]");
        assertThat(overtime).singleElement().satisfies(charge -> {
            assertThat(new BigDecimal(charge.get("amount").toString())).isEqualByComparingTo(amount);
            assertThat(charge.get("overtimeMinutes")).isEqualTo(minutes);
            assertThat(charge.get("status")).isEqualTo("CHARGED");
        });
    }

    @Then("the deposit is released")
    public void theDepositIsReleased() throws Exception {
        List<String> deposits = JsonPath.read(charges(), "$[?(@.type == 'DEPOSIT')].status");
        assertThat(deposits).containsExactly("RELEASED");
    }

    @Then("the overtime of the trip is {int} minutes and costs {bigdecimal}")
    public void theOvertimeOfTheTripIs(int minutes, BigDecimal cost) throws Exception {
        Number overtimeMinutes = JsonPath.read(http.body(), "$.overtimeMinutes");
        Number overtimeCost = JsonPath.read(http.body(), "$.overtimeCost");
        assertThat(overtimeMinutes.intValue()).isEqualTo(minutes);
        assertThat(new BigDecimal(overtimeCost.toString())).isEqualByComparingTo(cost);
    }

    @Then("I have no charge of type {string}")
    public void iHaveNoChargeOfType(String type) throws Exception {
        List<Object> found = JsonPath.read(charges(), "$[?(@.type == '" + type + "')]");
        assertThat(found).isEmpty();
    }

    @Then("I have no charges")
    public void iHaveNoCharges() throws Exception {
        assertThat(http.status()).isEqualTo(200);
        List<Object> found = JsonPath.read(http.body(), "$");
        assertThat(found).isEmpty();
    }

    // --- helpers ---

    private String charges() throws Exception {
        return mvc.perform(get("/api/me/charges").header(HttpHeaders.AUTHORIZATION, login.bearer()))
                .andReturn().getResponse().getContentAsString();
    }

    /** My charges as (type, amount, status), the amount with two decimals. */
    private List<List<String>> myCharges() throws Exception {
        List<Map<String, Object>> charges = JsonPath.read(charges(), "$");
        return charges.stream().map(charge -> List.of(charge.get("type").toString(),
                new BigDecimal(charge.get("amount").toString()).setScale(2).toPlainString(),
                charge.get("status").toString())).toList();
    }

    private static List<List<String>> rows(DataTable table) {
        return table.asMaps().stream()
                .map(row -> List.of(row.get("type"), new BigDecimal(row.get("amount")).setScale(2).toPlainString(),
                        row.get("status")))
                .toList();
    }
}
