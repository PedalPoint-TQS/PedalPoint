package tqs.ua.pedalpoint.backend.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import io.cucumber.java.Before;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.user.AppUserRepository;

/**
 * Step definitions for features/us17_register_ebikes.feature and features/us18_retire_reactivate.feature (PDP-46).
 * The operator works through the API (POST /api/operator/bikes and .../{id}/retire and .../{id}/reactivate) with the
 * token of the logged-in user. Steps shared with other features (hubs, parked e-bikes, trips, login, the state of an
 * e-bike with or without its hub, the response status) are defined in their own classes: Cucumber does not allow
 * two definitions of the same sentence.
 */
public class FleetSteps {

    /** An id that no hub has, for the scenario with an unknown hub. */
    private static final long UNKNOWN_HUB_ID = 999_999L;

    private final MockMvc mvc;
    private final HttpSteps http;
    private final RoleAccessSteps login;
    private final BikeRepository bikeRepository;
    private final HubRepository hubRepository;
    private final AppUserRepository userRepository;

    public FleetSteps(MockMvc mvc, HttpSteps http, RoleAccessSteps login, BikeRepository bikeRepository,
            HubRepository hubRepository, AppUserRepository userRepository) {
        this.mvc = mvc;
        this.http = http;
        this.login = login;
        this.bikeRepository = bikeRepository;
        this.hubRepository = hubRepository;
        this.userRepository = userRepository;
    }

    /** The scenarios log in with the same accounts, so the accounts of earlier scenarios are removed. */
    @Before(value = "@PDP-46", order = 5_002)
    public void noAccounts() {
        userRepository.deleteAll();
    }

    // --- When ---

    @When("I register the e-bike {string} of type {string} with battery {int}% at hub {string}")
    public void iRegisterTheEBike(String code, String type, int battery, String hubName) throws Exception {
        long hubId = hubRepository.findByName(hubName).map(hub -> hub.getId()).orElse(UNKNOWN_HUB_ID);
        String body = """
                {"code": "%s", "type": "%s", "hubId": %d, "batteryLevel": %d}""".formatted(code, type, hubId, battery);
        http.remember(mvc.perform(post("/api/operator/bikes").header(HttpHeaders.AUTHORIZATION, login.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn());
    }

    @When("I retire the e-bike {string}")
    public void iRetireTheEBike(String code) throws Exception {
        callOn("retire", code);
    }

    @When("I reactivate the e-bike {string}")
    public void iReactivateTheEBike(String code) throws Exception {
        callOn("reactivate", code);
    }

    // --- Then ---

    @Then("the e-bike registration is rejected with the message {string}")
    public void theRegistrationIsRejected(String message) throws Exception {
        assertRejected(message);
    }

    @Then("the retirement is rejected with the message {string}")
    public void theRetirementIsRejected(String message) throws Exception {
        assertRejected(message);
    }

    @Then("the reactivation is rejected with the message {string}")
    public void theReactivationIsRejected(String message) throws Exception {
        assertRejected(message);
    }

    // --- helpers ---

    private void callOn(String action, String code) throws Exception {
        Long id = bikeRepository.findByCode(code).orElseThrow().getId();
        http.remember(mvc.perform(post("/api/operator/bikes/{id}/" + action, id)
                .header(HttpHeaders.AUTHORIZATION, login.bearer())).andReturn());
    }

    /** A rule of the fleet was not met: HTTP 409 and the message in the `detail` of the problem response. */
    private void assertRejected(String message) throws Exception {
        assertThat(http.status()).isEqualTo(409);
        assertThat((String) JsonPath.read(http.body(), "$.detail")).isEqualTo(message);
    }
}
