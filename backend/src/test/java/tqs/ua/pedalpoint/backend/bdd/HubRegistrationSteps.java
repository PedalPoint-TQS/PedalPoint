package tqs.ua.pedalpoint.backend.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.user.AppUserRepository;

/**
 * Step definitions for features/us16_register_hubs.feature (PDP-57). The operator registers hubs through the API
 * (POST /api/operator/hubs) with the token of the logged-in user, and the public listings (GET /api/hubs and
 * GET /api/hubs/{id}/bikes) show the result. Steps shared with other features (the hubs, login, registering
 * e-bikes, the state of an e-bike, the response status) are defined in their own classes.
 */
public class HubRegistrationSteps {

    private final MockMvc mvc;
    private final HttpSteps http;
    private final RoleAccessSteps login;
    private final HubRepository hubRepository;
    private final BikeRepository bikeRepository;
    private final AppUserRepository userRepository;

    /** Ids of the hubs registered by the scenario: they are removed afterwards, so the next scenario can use the name. */
    private final List<Long> registered = new ArrayList<>();

    public HubRegistrationSteps(MockMvc mvc, HttpSteps http, RoleAccessSteps login, HubRepository hubRepository,
            BikeRepository bikeRepository, AppUserRepository userRepository) {
        this.mvc = mvc;
        this.http = http;
        this.login = login;
        this.hubRepository = hubRepository;
        this.bikeRepository = bikeRepository;
        this.userRepository = userRepository;
    }

    /** The scenarios log in with the same accounts, so the accounts of earlier scenarios are removed. */
    @Before(value = "@PDP-57", order = 5_003)
    public void noAccounts() {
        userRepository.deleteAll();
    }

    /** The e-bikes parked at a hub of the scenario go first: they refer to the hub. */
    @After("@PDP-57")
    public void removeTheRegisteredHubs() {
        for (Long id : registered) {
            bikeRepository.findAll().stream()
                    .filter(bike -> bike.getHub() != null && id.equals(bike.getHub().getId()))
                    .forEach(bikeRepository::delete);
            hubRepository.deleteById(id);
        }
        registered.clear();
    }

    // --- Given and When ---

    @Given("I registered the hub {string} at latitude {double} and longitude {double} with capacity {int}")
    public void iRegisteredTheHub(String name, double latitude, double longitude, int capacity) throws Exception {
        iRegisterTheHub(name, latitude, longitude, capacity);
        assertThat(http.status()).as("the hub could not be registered: " + http.body()).isEqualTo(201);
    }

    @When("I register the hub {string} at latitude {double} and longitude {double} with capacity {int}")
    public void iRegisterTheHub(String name, double latitude, double longitude, int capacity) throws Exception {
        String body = """
                {"name": "%s", "latitude": %s, "longitude": %s, "capacity": %d}"""
                .formatted(name, latitude, longitude, capacity);
        http.remember(mvc.perform(post("/api/operator/hubs").header(HttpHeaders.AUTHORIZATION, login.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn());
        if (http.status() == 201) {
            registered.add(((Number) JsonPath.read(http.body(), "$.id")).longValue());
        }
    }

    // --- Then ---

    @Then("the hub {string} is listed with capacity {int} and {int} available e-bikes")
    public void theHubIsListed(String name, int capacity, int availableBikes) throws Exception {
        String hubs = mvc.perform(get("/api/hubs")).andReturn().getResponse().getContentAsString();
        List<Number> capacities = JsonPath.read(hubs, "$[?(@.name == '" + name + "')].capacity");
        List<Number> ids = JsonPath.read(hubs, "$[?(@.name == '" + name + "')].id");
        assertThat(capacities).as("hub " + name + " in GET /api/hubs").hasSize(1);
        assertThat(capacities.get(0).intValue()).isEqualTo(capacity);

        String bikes = mvc.perform(get("/api/hubs/{id}/bikes", ids.get(0).longValue())).andReturn().getResponse()
                .getContentAsString();
        assertThat((List<?>) JsonPath.read(bikes, "$")).hasSize(availableBikes);
    }

    @Then("the hub registration is rejected with status {int} and the message {string}")
    public void theHubRegistrationIsRejected(int status, String message) throws Exception {
        assertThat(http.status()).isEqualTo(status);
        assertThat((String) JsonPath.read(http.body(), "$.detail")).isEqualTo(message);
    }
}
