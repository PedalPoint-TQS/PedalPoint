package tqs.ua.pedalpoint.backend.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;

/**
 * Step definitions for features/us28_hub_capacity.feature (US-28, PDP-477). The capacity is changed through
 * PUT /api/client/hubs/{id}/capacity with the token of the logged-in user and read back from the database.
 */
public class HubCapacitySteps {

    private final MockMvc mvc;
    private final HttpSteps http;
    private final RoleAccessSteps login;
    private final HubRepository hubRepository;

    public HubCapacitySteps(MockMvc mvc, HttpSteps http, RoleAccessSteps login, HubRepository hubRepository) {
        this.mvc = mvc;
        this.http = http;
        this.login = login;
        this.hubRepository = hubRepository;
    }

    /** Creates the hub if needed and sets its capacity, so every scenario starts from the same value. */
    @Given("the hub {string} has a capacity of {int}")
    public void theHubHasACapacityOf(String name, int capacity) {
        Hub hub = hubRepository.findByName(name).orElseGet(() -> new Hub(name, capacity));
        hub.changeCapacity(capacity);
        hubRepository.save(hub);
    }

    @When("I change the capacity of the hub {string} to {int}")
    public void iChangeTheCapacityOfTheHubTo(String name, int capacity) throws Exception {
        changeCapacity(hubRepository.findByName(name).orElseThrow().getId(), capacity);
    }

    @When("I change the capacity of an unknown hub to {int}")
    public void iChangeTheCapacityOfAnUnknownHubTo(int capacity) throws Exception {
        changeCapacity(Long.MAX_VALUE, capacity);
    }

    @Then("the capacity of the hub {string} is {int}")
    public void theCapacityOfTheHubIs(String name, int capacity) {
        assertThat(hubRepository.findByName(name).orElseThrow().getCapacity()).isEqualTo(capacity);
    }

    private void changeCapacity(Long hubId, int capacity) throws Exception {
        http.remember(mvc.perform(put("/api/client/hubs/{id}/capacity", hubId)
                .header(HttpHeaders.AUTHORIZATION, login.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"capacity\": " + capacity + "}")).andReturn());
    }
}
