package tqs.ua.pedalpoint.backend.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import tqs.ua.pedalpoint.backend.TestcontainersConfiguration;
import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeType;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.security.JwtTokenService;
import tqs.ua.pedalpoint.backend.user.AppUser;
import tqs.ua.pedalpoint.backend.user.Role;
import tqs.ua.pedalpoint.backend.user.UserProfile;

/**
 * Integration test of PUT /api/client/hubs/{id}/capacity (PDP-477): full app + real PostgreSQL (Testcontainers), so
 * the role check of /api/client/**, the count of the parked e-bikes and the problem responses are checked together.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class HubCapacityApiIT {

    private static final String BIKE_PREFIX = "HC-";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private HubRepository hubRepository;
    @Autowired
    private BikeRepository bikeRepository;
    @Autowired
    private JwtTokenService tokens;

    private Hub hub;

    /** A hub of 6 docks with two parked e-bikes and a retired one, which does not take a dock. */
    @BeforeEach
    void hubWithEBikes() {
        hub = hubRepository.save(new Hub("Capacity IT hub", 6));
        bikeRepository.save(new Bike(BIKE_PREFIX + "1", BikeType.E_BIKE, BikeState.AVAILABLE, 80, hub));
        bikeRepository.save(new Bike(BIKE_PREFIX + "2", BikeType.CARGO_E_BIKE, BikeState.MAINTENANCE, 50, hub));
        bikeRepository.save(new Bike(BIKE_PREFIX + "3", BikeType.E_BIKE, BikeState.RETIRED, 0, hub));
    }

    @AfterEach
    void cleanUp() {
        bikeRepository.findAll().stream().filter(bike -> bike.getCode().startsWith(BIKE_PREFIX))
                .forEach(bikeRepository::delete);
        hubRepository.delete(hub);
    }

    @Requirement("PDP-477")
    @Test
    void theManagerChangesTheCapacityAndTheNewValueIsStored() throws Exception {
        changeCapacity(Role.CLIENT_MANAGER, hub.getId(), "{\"capacity\": 10}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(hub.getId()))
                .andExpect(jsonPath("$.name").value("Capacity IT hub"))
                .andExpect(jsonPath("$.capacity").value(10));

        assertThat(hubRepository.findById(hub.getId()).orElseThrow().getCapacity()).isEqualTo(10);
        mvc.perform(get("/api/hubs"))
                .andExpect(jsonPath("$[?(@.name == 'Capacity IT hub')].capacity").value(10));
    }

    @Requirement("PDP-477")
    @Test
    void theCapacityCanGoDownToTheParkedEBikesWithoutTheRetiredOne() throws Exception {
        changeCapacity(Role.CLIENT_MANAGER, hub.getId(), "{\"capacity\": 2}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.capacity").value(2));
    }

    @Requirement("PDP-477")
    @Test
    void aCapacityBelowTheParkedEBikesIs409AndNothingChanges() throws Exception {
        changeCapacity(Role.CLIENT_MANAGER, hub.getId(), "{\"capacity\": 1}")
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("The hub has 2 e-bikes"));

        assertThat(hubRepository.findById(hub.getId()).orElseThrow().getCapacity()).isEqualTo(6);
    }

    @Requirement("PDP-477")
    @ParameterizedTest
    @ValueSource(strings = {"{\"capacity\": 0}", "{\"capacity\": -4}", "{}"})
    void aCapacityThatIsNotGreaterThanZeroIs400AndNothingChanges(String body) throws Exception {
        changeCapacity(Role.CLIENT_MANAGER, hub.getId(), body)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Capacity must be greater than 0"));

        assertThat(hubRepository.findById(hub.getId()).orElseThrow().getCapacity()).isEqualTo(6);
    }

    @Requirement("PDP-477")
    @Test
    void anUnknownHubIs404() throws Exception {
        changeCapacity(Role.CLIENT_MANAGER, Long.MAX_VALUE, "{\"capacity\": 10}")
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Requirement("PDP-477")
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({ "USER, 403", "OPERATOR, 403", "TECHNICIAN, 403", "CLIENT_MANAGER, 200", "ADMIN, 200" })
    void onlyTheUniversityManagerAndTheAdminCanChangeTheCapacity(Role role, int expected) throws Exception {
        changeCapacity(role, hub.getId(), "{\"capacity\": 8}").andExpect(status().is(expected));
    }

    @Requirement("PDP-477")
    @Test
    void withoutATokenIs401() throws Exception {
        mvc.perform(put("/api/client/hubs/{id}/capacity", hub.getId())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"capacity\": 8}"))
                .andExpect(status().isUnauthorized());
    }

    @Requirement("PDP-477")
    @Test
    void theEndpointIsDocumentedInOpenApi() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/client/hubs/{id}/capacity'].put.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/client/hubs/{id}/capacity'].put.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/api/client/hubs/{id}/capacity'].put.responses['403']").exists())
                .andExpect(jsonPath("$.paths['/api/client/hubs/{id}/capacity'].put.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/api/client/hubs/{id}/capacity'].put.responses['409']").exists());
    }

    private ResultActions changeCapacity(Role role, Long hubId, String body) throws Exception {
        return mvc.perform(put("/api/client/hubs/{id}/capacity", hubId)
                .header(HttpHeaders.AUTHORIZATION, bearer(role))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String bearer(Role role) {
        AppUser user = new AppUser("capacity-" + role.name().toLowerCase() + "@ua.pt", "unused", role,
                UserProfile.STAFF);
        return "Bearer " + tokens.issueToken(user).accessToken();
    }
}
