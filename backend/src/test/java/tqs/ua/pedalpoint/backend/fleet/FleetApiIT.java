package tqs.ua.pedalpoint.backend.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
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
    /** Hubs registered by the tests of US-16 start with this, so that they can be removed afterwards. */
    private static final String HUB_PREFIX = "Hub IT ";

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
        hubRepository.findAll().stream().filter(registered -> registered.getName().startsWith(HUB_PREFIX))
                .forEach(hubRepository::delete);
    }

    // --- security ---

    @Requirement("PDP-46")
    @Test
    void everyFleetEndpointNeedsAToken() throws Exception {
        mvc.perform(post("/api/operator/bikes").contentType(MediaType.APPLICATION_JSON).content(body("FL-1", hub, 80)))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/operator/bikes/1/retire")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/operator/bikes/1/reactivate")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/operator/bikes")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/operator/hubs").contentType(MediaType.APPLICATION_JSON)
                .content(hubBody("Hub IT 1", 40.63, -8.65, 6))).andExpect(status().isUnauthorized());
    }

    @Requirement("PDP-46")
    @Test
    void aUserWithoutTheOperatorRoleGetsForbidden() throws Exception {
        Bike bike = bike("FL-1", BikeState.AVAILABLE, 80, hub);

        register(Role.USER, "FL-2", hub, 80).andExpect(status().isForbidden());
        registerHub(Role.USER, "Hub IT forbidden", 40.63, -8.65, 6).andExpect(status().isForbidden());
        assertThat(hubRepository.existsByNameIgnoreCase("Hub IT forbidden")).isFalse();
        asRole(Role.USER, "/api/operator/bikes/" + bike.getId() + "/retire").andExpect(status().isForbidden());
        asRole(Role.USER, "/api/operator/bikes/" + bike.getId() + "/reactivate").andExpect(status().isForbidden());
        fleet(Role.USER, "").andExpect(status().isForbidden());

        assertThat(bikeRepository.findByCode("FL-2")).isEmpty();
        assertThat(bikeRepository.findByCode("FL-1").orElseThrow().getState()).isEqualTo(BikeState.AVAILABLE);
    }

    // --- list the fleet (PDP-51) ---

    @Requirement("PDP-51")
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

    @Requirement("PDP-51")
    @Test
    void anAdminCanListTheFleetToo() throws Exception {
        bike("FL-1", BikeState.AVAILABLE, 90, hub);

        fleet(Role.ADMIN, "?hubId=" + hub.getId()).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("FL-1"));
    }

    @Requirement("PDP-51")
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

    @Requirement("PDP-51")
    @Test
    void anUnknownHubGivesAnEmptyListAndAnUnknownStateA400() throws Exception {
        fleet(Role.OPERATOR, "?hubId=999999").andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        fleet(Role.OPERATOR, "?state=BROKEN").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").exists());
    }

    @Requirement("PDP-51")
    @Test
    void aHubIdThatIsNotANumberIsA400ProblemResponse() throws Exception {
        fleet(Role.OPERATOR, "?hubId=abc").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").exists());
    }

    @Requirement("PDP-51")
    @Test
    void theFleetIsLoadedWithItsHubsInOneQuery() {
        bike("FL-1", BikeState.AVAILABLE, 90, hub);

        // outside a transaction the entities are detached: a lazy hub would throw LazyInitializationException
        List<Bike> fleet = bikeRepository.findFleet(hub.getId(), null);

        assertThat(fleet).extracting(b -> b.getHub().getName()).containsExactly("Fleet IT hub");
    }

    // --- register ---

    @Requirement("PDP-46")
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

    @Requirement("PDP-46")
    @Test
    void anAdminCanRegisterToo() throws Exception {
        register(Role.ADMIN, "FL-1", hub, 80).andExpect(status().isCreated());
    }

    @Requirement("PDP-46")
    @Test
    void aLowBatteryEBikeIsChargingAndNotListed() throws Exception {
        register(Role.OPERATOR, "FL-1", hub, 19)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.state").value("CHARGING"));

        mvc.perform(get("/api/hubs/{id}/bikes", hub.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Requirement("PDP-46")
    @Test
    void aCodeThatAlreadyExistsIsRejectedAndTheFirstEBikeIsKept() throws Exception {
        register(Role.OPERATOR, "FL-1", hub, 80).andExpect(status().isCreated());

        register(Role.OPERATOR, "FL-1", hub, 50)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("E-bike code already exists"));

        assertThat(bikeRepository.findByCode("FL-1").orElseThrow().getBatteryLevel()).isEqualTo(80);
    }

    @Requirement("PDP-46")
    @Test
    void aFullHubIsRejectedAndARetiredEBikeFreesItsDock() throws Exception {
        long first = idOf(register(Role.OPERATOR, "FL-1", tiny, 80).andExpect(status().isCreated()));

        register(Role.OPERATOR, "FL-2", tiny, 80)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("This hub is full"));

        asRole(Role.OPERATOR, "/api/operator/bikes/" + first + "/retire").andExpect(status().isOk());
        register(Role.OPERATOR, "FL-2", tiny, 80).andExpect(status().isCreated());
    }

    @Requirement("PDP-46")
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

    @Requirement("PDP-46")
    @Test
    void anUnknownHubIsA404() throws Exception {
        mvc.perform(post("/api/operator/bikes").header(HttpHeaders.AUTHORIZATION, bearer(Role.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"FL-1\",\"type\":\"E_BIKE\",\"hubId\":999999,\"batteryLevel\":80}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").exists());
    }

    // --- register a hub (US-16) ---

    @Requirement("PDP-57")
    @Test
    void anOperatorRegistersAHubAndUsersSeeItWithNoEBikes() throws Exception {
        long id = idOf(registerHub(Role.OPERATOR, "Hub IT Reitoria", 40.6303, -8.6574, 6)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Hub IT Reitoria"))
                .andExpect(jsonPath("$.latitude").value(40.6303))
                .andExpect(jsonPath("$.longitude").value(-8.6574))
                .andExpect(jsonPath("$.capacity").value(6)));

        // the public listings of US-04 show the new hub, with no e-bikes
        mvc.perform(get("/api/hubs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == 'Hub IT Reitoria')].capacity").value(6));
        mvc.perform(get("/api/hubs/{id}/bikes", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Requirement("PDP-57")
    @Test
    void aNewHubCanReceiveEBikesUpToItsCapacity() throws Exception {
        long id = idOf(registerHub(Role.OPERATOR, "Hub IT dock", 40.6303, -8.6574, 1).andExpect(status().isCreated()));
        Hub registered = hubRepository.findById(id).orElseThrow();

        register(Role.OPERATOR, "FL-1", registered, 100).andExpect(status().isCreated());
        register(Role.OPERATOR, "FL-2", registered, 100)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("This hub is full"));
    }

    @Requirement("PDP-57")
    @Test
    void anAdminCanRegisterAHubToo() throws Exception {
        registerHub(Role.ADMIN, "Hub IT admin", 40.6303, -8.6574, 2).andExpect(status().isCreated());
    }

    @Requirement("PDP-57")
    @Test
    void aNameThatExistsIgnoringCaseIsRejectedAndTheFirstHubIsKept() throws Exception {
        registerHub(Role.OPERATOR, "Hub IT Biblioteca", 40.632, -8.6595, 8).andExpect(status().isCreated());

        registerHub(Role.OPERATOR, "hub it biblioteca", 40.64, -8.65, 4)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Hub name already exists"));
        registerHub(Role.OPERATOR, "Hub IT Biblioteca", 40.64, -8.65, 4).andExpect(status().isConflict());

        assertThat(hubRepository.findAll().stream()
                .filter(registered -> registered.getName().equalsIgnoreCase("Hub IT Biblioteca")))
                .singleElement().satisfies(kept -> assertThat(kept.getCapacity()).isEqualTo(8));
    }

    @Requirement("PDP-57")
    @Test
    void theDatabaseRefusesASecondHubWhoseNameDiffersOnlyInCase() {
        hubRepository.saveAndFlush(new Hub("Hub IT Reitoria", 6));

        // straight to the repository, as two registrations at the same time would do after both passed the check
        assertThatThrownBy(() -> hubRepository.saveAndFlush(new Hub("HUB IT REITORIA", 6)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Requirement("PDP-57")
    @ParameterizedTest
    @CsvSource({
            "0,40.63,-8.65,Capacity must be greater than 0",
            "-2,40.63,-8.65,Capacity must be greater than 0",
            "6,91,-8.65,Invalid location",
            "6,-91,-8.65,Invalid location",
            "6,40.63,181,Invalid location",
            "6,40.63,-181,Invalid location" })
    void anInvalidHubIsRejectedWithItsMessageAndNotSaved(int capacity, double latitude, double longitude,
            String message) throws Exception {
        registerHub(Role.OPERATOR, "Hub IT invalid", latitude, longitude, capacity)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(message));

        assertThat(hubRepository.existsByNameIgnoreCase("Hub IT invalid")).isFalse();
    }

    @Requirement("PDP-57")
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"latitude\":40.63,\"longitude\":-8.65,\"capacity\":6}",
            "{\"name\":\"\",\"latitude\":40.63,\"longitude\":-8.65,\"capacity\":6}",
            "{\"name\":\"   \",\"latitude\":40.63,\"longitude\":-8.65,\"capacity\":6}",
            "{\"name\":\"Hub IT json\",\"latitude\":40.63,\"longitude\":-8.65}",
            "{\"name\":\"Hub IT json\",\"longitude\":-8.65,\"capacity\":6}",
            "{\"name\":\"Hub IT json\",\"latitude\":\"north\",\"longitude\":-8.65,\"capacity\":6}",
            "not json" })
    void aHubWithMissingOrMalformedDataIsRejectedWithA400(String json) throws Exception {
        mvc.perform(post("/api/operator/hubs").header(HttpHeaders.AUTHORIZATION, bearer(Role.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest());

        assertThat(hubRepository.existsByNameIgnoreCase("Hub IT json")).isFalse();
    }

    @Requirement("PDP-57")
    @Test
    void aNameLongerThanTheColumnIsRejectedWithA400() throws Exception {
        registerHub(Role.OPERATOR, "Hub IT " + "x".repeat(100), 40.63, -8.65, 6).andExpect(status().isBadRequest());
    }

    // --- retire and reactivate ---

    @Requirement("PDP-46")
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

    @Requirement("PDP-46")
    @Test
    void aRetiredEBikeWithALowBatteryComesBackCharging() throws Exception {
        Bike bike = bike("FL-1", BikeState.RETIRED, 15, hub);

        asRole(Role.OPERATOR, "/api/operator/bikes/" + bike.getId() + "/reactivate")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CHARGING"));
    }

    @Requirement("PDP-46")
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

    @Requirement("PDP-46")
    @Test
    void onlyARetiredEBikeCanBeReactivated() throws Exception {
        Bike bike = bike("FL-1", BikeState.AVAILABLE, 80, hub);

        asRole(Role.OPERATOR, "/api/operator/bikes/" + bike.getId() + "/reactivate")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Only a retired e-bike can be reactivated"));
    }

    @Requirement("PDP-46")
    @Test
    void aRetiredEBikeCannotBeReactivatedAtAFullHub() throws Exception {
        bike("FL-1", BikeState.AVAILABLE, 80, tiny);
        Bike retired = bike("FL-2", BikeState.RETIRED, 80, tiny);

        asRole(Role.OPERATOR, "/api/operator/bikes/" + retired.getId() + "/reactivate")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("This hub is full"));
    }

    @Requirement("PDP-46")
    @Test
    void anUnknownEBikeIsA404() throws Exception {
        asRole(Role.OPERATOR, "/api/operator/bikes/999999/retire").andExpect(status().isNotFound());
        asRole(Role.OPERATOR, "/api/operator/bikes/999999/reactivate").andExpect(status().isNotFound());
    }

    // --- documentation ---

    @Requirement("PDP-46")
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
                .andExpect(jsonPath("$.paths['/api/operator/hubs'].post.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/operator/hubs'].post.responses['201']").exists())
                .andExpect(jsonPath("$.paths['/api/operator/hubs'].post.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/api/operator/hubs'].post.responses['403']").exists())
                .andExpect(jsonPath("$.paths['/api/operator/hubs'].post.responses['409']").exists())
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

    private static String hubBody(String name, double latitude, double longitude, int capacity) {
        return "{\"name\":\"%s\",\"latitude\":%s,\"longitude\":%s,\"capacity\":%d}"
                .formatted(name, latitude, longitude, capacity);
    }

    private ResultActions registerHub(Role role, String name, double latitude, double longitude, int capacity)
            throws Exception {
        return mvc.perform(post("/api/operator/hubs").header(HttpHeaders.AUTHORIZATION, bearer(role))
                .contentType(MediaType.APPLICATION_JSON).content(hubBody(name, latitude, longitude, capacity)));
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
