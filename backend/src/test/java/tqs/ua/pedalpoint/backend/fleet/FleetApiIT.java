package tqs.ua.pedalpoint.backend.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import tqs.ua.pedalpoint.backend.security.JwtTokenService;
import tqs.ua.pedalpoint.backend.user.AppUser;
import tqs.ua.pedalpoint.backend.user.Role;
import tqs.ua.pedalpoint.backend.user.UserProfile;

/**
 * Integration test: full app + real PostgreSQL (Testcontainers), so the security of /api/operator/**, the unique
 * index on the code, the dock count and the problem responses are checked together. The rules are covered by
 * FleetServiceTest and the Cucumber scenarios (us17_register_ebikes.feature, us18_retire_reactivate.feature).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class FleetApiIT {

    private static final String PREFIX = "FL-";

    private final MockMvc mvc;
    private final BikeRepository bikeRepository;
    private final HubRepository hubRepository;
    private final JwtTokenService tokens;

    private Hub hub;
    private Hub tiny;

    FleetApiIT(MockMvc mvc, BikeRepository bikeRepository, HubRepository hubRepository, JwtTokenService tokens) {
        this.mvc = mvc;
        this.bikeRepository = bikeRepository;
        this.hubRepository = hubRepository;
        this.tokens = tokens;
    }

    @BeforeEach
    void hubs() {
        hub = hubRepository.save(new Hub("Fleet IT hub", 10));
        tiny = hubRepository.save(new Hub("Fleet IT tiny", 1));
    }

    @AfterEach
    void cleanUp() {
        bikeRepository.findAll().stream().filter(bike -> bike.getCode().startsWith(PREFIX))
                .forEach(bikeRepository::delete);
        hubRepository.deleteAll(List.of(hub, tiny));
    }

    // --- security ---

    @Test
    void everyFleetEndpointNeedsAToken() throws Exception {
        mvc.perform(post("/api/operator/bikes").contentType(MediaType.APPLICATION_JSON).content(body("FL-1", hub, 80)))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/operator/bikes/1/retire")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/operator/bikes/1/reactivate")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/operator/bikes")).andExpect(status().isUnauthorized());
    }

    @Test
    void aUserWithoutTheOperatorRoleGetsForbidden() throws Exception {
        Bike bike = bike("FL-1", BikeState.AVAILABLE, 80, hub);

        register(Role.USER, "FL-2", hub, 80).andExpect(status().isForbidden());
        asRole(Role.USER, "/api/operator/bikes/" + bike.getId() + "/retire").andExpect(status().isForbidden());
        asRole(Role.USER, "/api/operator/bikes/" + bike.getId() + "/reactivate").andExpect(status().isForbidden());
        fleet(Role.USER, "").andExpect(status().isForbidden());

        assertThat(bikeRepository.findByCode("FL-2")).isEmpty();
        assertThat(bikeRepository.findByCode("FL-1").orElseThrow().getState()).isEqualTo(BikeState.AVAILABLE);
    }

    // --- list the fleet (PDP-51) ---

    @Test
    void theFleetHasEveryStateOrderedByHubThenCodeWithInUseLast() throws Exception {
        // created out of order: the order comes from the query
        bike("FL-4", BikeState.IN_USE, 60, null);
        bike("FL-3", BikeState.RETIRED, 50, tiny);
        bike("FL-2", BikeState.MAINTENANCE, 40, hub);
        bike("FL-1", BikeState.AVAILABLE, 90, hub);
        bike("FL-5", BikeState.CHARGING, 10, hub);
        bike("FL-6", BikeState.RESERVED, 80, hub);

        String response = fleet(Role.OPERATOR, "").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // other tests and the seed data may have e-bikes too: only ours are checked
        List<String> codes = JsonPath.read(response, "$[?(@.code =~ /FL-.*/)].code");
        // "Fleet IT hub" < "Fleet IT tiny"; the e-bike in use has no hub
        assertThat(codes).containsExactly("FL-1", "FL-2", "FL-5", "FL-6", "FL-3", "FL-4");
        List<String> states = JsonPath.read(response, "$[?(@.code =~ /FL-.*/)].state");
        assertThat(states).containsExactly("AVAILABLE", "MAINTENANCE", "CHARGING", "RESERVED", "RETIRED", "IN_USE");
        List<String> hubs = JsonPath.read(response, "$[?(@.code == 'FL-3')].hub");
        assertThat(hubs).containsExactly("Fleet IT tiny");
        List<Object> inUseHub = JsonPath.read(response, "$[?(@.code == 'FL-4')].hubId");
        assertThat(inUseHub).containsExactly((Object) null);
    }

    @Test
    void anAdminCanListTheFleetToo() throws Exception {
        bike("FL-1", BikeState.AVAILABLE, 90, hub);

        fleet(Role.ADMIN, "?hubId=" + hub.getId()).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("FL-1"));
    }

    @Test
    void theFleetCanBeFilteredByHubByStateOrBoth() throws Exception {
        bike("FL-1", BikeState.AVAILABLE, 90, hub);
        bike("FL-2", BikeState.RETIRED, 50, hub);
        bike("FL-3", BikeState.RETIRED, 50, tiny);

        fleet(Role.OPERATOR, "?hubId=" + hub.getId()).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].code").value("FL-1"))
                .andExpect(jsonPath("$[1].code").value("FL-2"));

        String retired = fleet(Role.OPERATOR, "?state=RETIRED").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> states = JsonPath.read(retired, "$[*].state");
        assertThat(states).isNotEmpty().allMatch("RETIRED"::equals);
        List<String> codes = JsonPath.read(retired, "$[?(@.code =~ /FL-.*/)].code");
        assertThat(codes).containsExactly("FL-2", "FL-3");

        fleet(Role.OPERATOR, "?hubId=" + hub.getId() + "&state=RETIRED").andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].code").value("FL-2"));
    }

    @Test
    void anUnknownHubGivesAnEmptyListAndAnUnknownStateA400() throws Exception {
        fleet(Role.OPERATOR, "?hubId=999999").andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        fleet(Role.OPERATOR, "?state=BROKEN").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").exists());
    }

    @Test
    void aHubIdThatIsNotANumberIsA400ProblemResponse() throws Exception {
        fleet(Role.OPERATOR, "?hubId=abc").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").exists());
    }

    @Test
    void theFleetIsLoadedWithItsHubsInOneQuery() {
        bike("FL-1", BikeState.AVAILABLE, 90, hub);

        // outside a transaction the entities are detached: a lazy hub would throw LazyInitializationException
        List<Bike> fleet = bikeRepository.findFleet(hub.getId(), null);

        assertThat(fleet).extracting(b -> b.getHub().getName()).containsExactly("Fleet IT hub");
    }

    // --- register ---

    @Test
    void anOperatorRegistersAnEBikeAndUsersSeeItAtTheHub() throws Exception {
        register(Role.OPERATOR, "FL-1", hub, 100)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("FL-1"))
                .andExpect(jsonPath("$.type").value("E_BIKE"))
                .andExpect(jsonPath("$.state").value("AVAILABLE"))
                .andExpect(jsonPath("$.batteryLevel").value(100))
                .andExpect(jsonPath("$.hub").value("Fleet IT hub"));

        // the public listing of US-04 is unchanged and shows the new e-bike
        mvc.perform(get("/api/hubs/{id}/bikes", hub.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("FL-1"));
    }

    @Test
    void anAdminCanRegisterToo() throws Exception {
        register(Role.ADMIN, "FL-1", hub, 80).andExpect(status().isCreated());
    }

    @Test
    void aLowBatteryEBikeIsChargingAndNotListed() throws Exception {
        register(Role.OPERATOR, "FL-1", hub, 19)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.state").value("CHARGING"));

        mvc.perform(get("/api/hubs/{id}/bikes", hub.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void aCodeThatAlreadyExistsIsRejectedAndTheFirstEBikeIsKept() throws Exception {
        register(Role.OPERATOR, "FL-1", hub, 80).andExpect(status().isCreated());

        register(Role.OPERATOR, "FL-1", hub, 50)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("E-bike code already exists"));

        assertThat(bikeRepository.findByCode("FL-1").orElseThrow().getBatteryLevel()).isEqualTo(80);
    }

    @Test
    void aFullHubIsRejectedAndARetiredEBikeFreesItsDock() throws Exception {
        long first = idOf(register(Role.OPERATOR, "FL-1", tiny, 80).andExpect(status().isCreated()));

        register(Role.OPERATOR, "FL-2", tiny, 80)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("This hub is full"));

        asRole(Role.OPERATOR, "/api/operator/bikes/" + first + "/retire").andExpect(status().isOk());
        register(Role.OPERATOR, "FL-2", tiny, 80).andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"code\":\"\",\"type\":\"E_BIKE\",\"hubId\":1,\"batteryLevel\":80}",
            "{\"code\":\"FL-1\",\"type\":\"SCOOTER\",\"hubId\":1,\"batteryLevel\":80}",
            "{\"code\":\"FL-1\",\"type\":\"E_BIKE\",\"hubId\":1,\"batteryLevel\":101}",
            "{\"code\":\"FL-1\",\"type\":\"E_BIKE\",\"hubId\":1,\"batteryLevel\":-1}",
            "{\"code\":\"FL-1\",\"type\":\"E_BIKE\",\"batteryLevel\":80}",
            "{\"code\":\"FL-1\",\"type\":\"E_BIKE\",\"hubId\":1}",
            "{\"code\":\"FL-123456789012345678901\",\"type\":\"E_BIKE\",\"hubId\":1,\"batteryLevel\":80}",
            "not json" })
    void invalidDataIsRejectedWithA400(String json) throws Exception {
        mvc.perform(post("/api/operator/bikes").header(HttpHeaders.AUTHORIZATION, bearer(Role.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest());

        assertThat(bikeRepository.findByCode("FL-1")).isEmpty();
    }

    @Test
    void anUnknownHubIsA404() throws Exception {
        mvc.perform(post("/api/operator/bikes").header(HttpHeaders.AUTHORIZATION, bearer(Role.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"FL-1\",\"type\":\"E_BIKE\",\"hubId\":999999,\"batteryLevel\":80}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").exists());
    }

    // --- retire and reactivate ---

    @Test
    void retiringRemovesTheEBikeFromTheListingAndReactivatingBringsItBack() throws Exception {
        Bike bike = bike("FL-1", BikeState.AVAILABLE, 80, hub);

        asRole(Role.OPERATOR, "/api/operator/bikes/" + bike.getId() + "/retire")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("RETIRED"));
        mvc.perform(get("/api/hubs/{id}/bikes", hub.getId())).andExpect(jsonPath("$").isEmpty());

        asRole(Role.OPERATOR, "/api/operator/bikes/" + bike.getId() + "/reactivate")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("AVAILABLE"));
        mvc.perform(get("/api/hubs/{id}/bikes", hub.getId())).andExpect(jsonPath("$[0].code").value("FL-1"));
    }

    @Test
    void aRetiredEBikeWithALowBatteryComesBackCharging() throws Exception {
        Bike bike = bike("FL-1", BikeState.RETIRED, 15, hub);

        asRole(Role.OPERATOR, "/api/operator/bikes/" + bike.getId() + "/reactivate")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CHARGING"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "RESERVED", "IN_USE" })
    void aReservedOrUsedEBikeCannotBeRetired(String state) throws Exception {
        BikeState bikeState = BikeState.valueOf(state);
        Bike bike = bike("FL-1", bikeState, 80, bikeState == BikeState.IN_USE ? null : hub);

        asRole(Role.OPERATOR, "/api/operator/bikes/" + bike.getId() + "/retire")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(
                        bikeState == BikeState.IN_USE ? "This e-bike is in use" : "This e-bike is reserved"));

        assertThat(bikeRepository.findByCode("FL-1").orElseThrow().getState()).isEqualTo(bikeState);
    }

    @Test
    void onlyARetiredEBikeCanBeReactivated() throws Exception {
        Bike bike = bike("FL-1", BikeState.AVAILABLE, 80, hub);

        asRole(Role.OPERATOR, "/api/operator/bikes/" + bike.getId() + "/reactivate")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Only a retired e-bike can be reactivated"));
    }

    @Test
    void aRetiredEBikeCannotBeReactivatedAtAFullHub() throws Exception {
        bike("FL-1", BikeState.AVAILABLE, 80, tiny);
        Bike retired = bike("FL-2", BikeState.RETIRED, 80, tiny);

        asRole(Role.OPERATOR, "/api/operator/bikes/" + retired.getId() + "/reactivate")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("This hub is full"));
    }

    @Test
    void anUnknownEBikeIsA404() throws Exception {
        asRole(Role.OPERATOR, "/api/operator/bikes/999999/retire").andExpect(status().isNotFound());
        asRole(Role.OPERATOR, "/api/operator/bikes/999999/reactivate").andExpect(status().isNotFound());
    }

    // --- documentation ---

    @Test
    void theApiDocsDescribeTheFleetEndpointsWithBearerAuthAndTheirErrors() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/operator/bikes'].get.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/operator/bikes'].get.parameters[*].name").value(
                        containsInAnyOrder("hubId", "state")))
                .andExpect(jsonPath("$.paths['/api/operator/bikes'].get.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/operator/bikes'].get.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/api/operator/bikes'].get.responses['401']").exists())
                .andExpect(jsonPath("$.paths['/api/operator/bikes'].get.responses['403']").exists())
                .andExpect(jsonPath("$.components.schemas.FleetBikeDto.properties.hubId.description")
                        .value(containsString("null while it is in use")))
                .andExpect(jsonPath("$.components.schemas.FleetBikeDto.properties.hub.description")
                        .value(containsString("null while it is in use")))
                .andExpect(jsonPath("$.paths['/api/operator/bikes'].post.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/operator/bikes'].post.responses['201']").exists())
                .andExpect(jsonPath("$.paths['/api/operator/bikes'].post.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/api/operator/bikes'].post.responses['403']").exists())
                .andExpect(jsonPath("$.paths['/api/operator/bikes'].post.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/api/operator/bikes'].post.responses['409']").exists())
                .andExpect(jsonPath("$.paths['/api/operator/bikes/{id}/retire'].post.responses['409']").exists())
                .andExpect(jsonPath("$.paths['/api/operator/bikes/{id}/reactivate'].post.responses['409']").exists());
    }

    // --- helpers ---

    private Bike bike(String code, BikeState state, int battery, Hub parkedAt) {
        return bikeRepository.save(new Bike(code, BikeType.E_BIKE, state, battery, parkedAt));
    }

    private static String body(String code, Hub hub, int battery) {
        return "{\"code\":\"%s\",\"type\":\"E_BIKE\",\"hubId\":%d,\"batteryLevel\":%d}"
                .formatted(code, hub.getId(), battery);
    }

    private ResultActions register(Role role, String code, Hub hub, int battery) throws Exception {
        return mvc.perform(post("/api/operator/bikes").header(HttpHeaders.AUTHORIZATION, bearer(role))
                .contentType(MediaType.APPLICATION_JSON).content(body(code, hub, battery)));
    }

    private ResultActions fleet(Role role, String query) throws Exception {
        return mvc.perform(get("/api/operator/bikes" + query).header(HttpHeaders.AUTHORIZATION, bearer(role)));
    }

    private ResultActions asRole(Role role, String path) throws Exception {
        return mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, bearer(role)));
    }

    private long idOf(ResultActions result) throws Exception {
        String response = result.andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    private String bearer(Role role) {
        AppUser user = new AppUser("fleet-" + role.name().toLowerCase() + "@ua.pt", "unused", role,
                UserProfile.STAFF);
        return "Bearer " + tokens.issueToken(user).accessToken();
    }
}
