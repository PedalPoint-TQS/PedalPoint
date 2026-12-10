package tqs.ua.pedalpoint.backend.ticket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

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
import tqs.ua.pedalpoint.backend.security.JwtTokenService;
import tqs.ua.pedalpoint.backend.user.AppUser;
import tqs.ua.pedalpoint.backend.user.AppUserRepository;
import tqs.ua.pedalpoint.backend.user.Role;
import tqs.ua.pedalpoint.backend.user.UserProfile;

/**
 * Integration test: full app + real PostgreSQL (Testcontainers), so the security of /api/operator/** and
 * /api/technician/**, the migration, the e-bike state in the database and the problem responses are checked together.
 * The rules are covered by TicketServiceTest and the Cucumber scenarios (us25, us26, us27).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class TicketApiIT {

    private static final String PREFIX = "TK-";
    private static final String SOFIA = "tk-sofia@ua.pt";
    private static final String JOAO = "tk-joao@ua.pt";
    private static final String TIAGO = "tk-tiago@ua.pt";

    private final MockMvc mvc;
    private final TicketRepository ticketRepository;
    private final BikeRepository bikeRepository;
    private final HubRepository hubRepository;
    private final AppUserRepository userRepository;
    private final JwtTokenService tokens;

    private Hub hub;

    TicketApiIT(MockMvc mvc, TicketRepository ticketRepository, BikeRepository bikeRepository,
            HubRepository hubRepository, AppUserRepository userRepository, JwtTokenService tokens) {
        this.mvc = mvc;
        this.ticketRepository = ticketRepository;
        this.bikeRepository = bikeRepository;
        this.hubRepository = hubRepository;
        this.userRepository = userRepository;
        this.tokens = tokens;
    }

    @BeforeEach
    void setUp() {
        hub = hubRepository.save(new Hub("Ticket IT hub", 10));
        account(SOFIA, Role.TECHNICIAN);
        account(JOAO, Role.TECHNICIAN);
        account(TIAGO, Role.USER);
    }

    /** The database is shared with the other integration tests: tickets go first, they refer to the e-bikes. */
    @AfterEach
    void cleanUp() {
        ticketRepository.deleteAll();
        bikeRepository.findAll().stream().filter(bike -> bike.getCode().startsWith(PREFIX))
                .forEach(bikeRepository::delete);
        hubRepository.delete(hub);
        userRepository.findAll().stream().filter(user -> user.getEmail().startsWith("tk-"))
                .forEach(userRepository::delete);
    }

    // --- security ---

    @Requirement("PDP-62")
    @Test
    void everyTicketEndpointNeedsAToken() throws Exception {
        mvc.perform(post("/api/operator/tickets").contentType(MediaType.APPLICATION_JSON).content(body("TK-1")))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/operator/tickets")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/operator/tickets/1/technician")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/technician/tickets")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/technician/tickets/1/close")).andExpect(status().isUnauthorized());
    }

    @Requirement("PDP-62")
    @Test
    void usersAndTechniciansCannotOpenTicketsAndUsersCannotSeeThem() throws Exception {
        bike("TK-1", BikeState.AVAILABLE, 80);

        open(TIAGO, Role.USER, "TK-1").andExpect(status().isForbidden());
        open(SOFIA, Role.TECHNICIAN, "TK-1").andExpect(status().isForbidden());
        mvc.perform(get("/api/technician/tickets").header(HttpHeaders.AUTHORIZATION, bearer(TIAGO, Role.USER)))
                .andExpect(status().isForbidden());

        assertThat(ticketRepository.count()).isZero();
        assertThat(state("TK-1")).isEqualTo(BikeState.AVAILABLE);
    }

    // --- open ---

    @Requirement("PDP-62")
    @Test
    void anOperatorOpensATicketAndTheEBikeLeavesTheListing() throws Exception {
        bike("TK-1", BikeState.AVAILABLE, 80);

        open("tk-rui@ua.pt", Role.OPERATOR, "TK-1")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bikeCode").value("TK-1"))
                .andExpect(jsonPath("$.hub").value("Ticket IT hub"))
                .andExpect(jsonPath("$.type").value("REPAIR"))
                .andExpect(jsonPath("$.severity").value("CRITICAL"))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.outOfSla").value(false))
                .andExpect(jsonPath("$.technicianEmail").doesNotExist());

        assertThat(state("TK-1")).isEqualTo(BikeState.MAINTENANCE);
        mvc.perform(get("/api/hubs/{id}/bikes", hub.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Requirement("PDP-62")
    @Test
    void anAdminCanOpenTicketsToo() throws Exception {
        bike("TK-1", BikeState.CHARGING, 5);

        open("tk-admin@ua.pt", Role.ADMIN, "TK-1").andExpect(status().isCreated());
    }

    @Requirement("PDP-62")
    @Test
    void aTicketForAnEBikeInUseIsRejected() throws Exception {
        bike("TK-1", BikeState.IN_USE, 80);

        open("tk-rui@ua.pt", Role.OPERATOR, "TK-1")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(TicketService.CANNOT_OPEN));
        assertThat(state("TK-1")).isEqualTo(BikeState.IN_USE);
    }

    @Requirement("PDP-62")
    @Test
    void anUnknownEBikeOrInvalidDataIsRejected() throws Exception {
        open("tk-rui@ua.pt", Role.OPERATOR, "TK-404").andExpect(status().isNotFound());

        mvc.perform(post("/api/operator/tickets").header(HttpHeaders.AUTHORIZATION, bearer("tk-rui@ua.pt", Role.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON).content("{\"bikeCode\": \"TK-1\", \"type\": \"REPAIR\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/operator/tickets").header(HttpHeaders.AUTHORIZATION, bearer("tk-rui@ua.pt", Role.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"bikeCode\": \"TK-1\", \"type\": \"PAINT\", \"severity\": \"CRITICAL\"}"))
                .andExpect(status().isBadRequest());
    }

    // --- assign, list, close ---

    @Requirement("PDP-62")
    @Test
    void theAssignedTechnicianSeesAndClosesTheTicket() throws Exception {
        bike("TK-1", BikeState.AVAILABLE, 80);
        long id = idOf(open("tk-rui@ua.pt", Role.OPERATOR, "TK-1"));

        assign(id, SOFIA).andExpect(status().isOk()).andExpect(jsonPath("$.technicianEmail").value(SOFIA));
        mvc.perform(get("/api/technician/tickets").header(HttpHeaders.AUTHORIZATION, bearer(SOFIA, Role.TECHNICIAN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(containsInAnyOrder((int) id)));
        mvc.perform(get("/api/technician/tickets").header(HttpHeaders.AUTHORIZATION, bearer(JOAO, Role.TECHNICIAN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        close(id, JOAO)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(TicketService.NOT_YOURS));
        close(id, SOFIA)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.slaBreached").value(false));
        close(id, SOFIA)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(TicketService.ALREADY_CLOSED));

        assertThat(state("TK-1")).isEqualTo(BikeState.AVAILABLE);
    }

    @Requirement("PDP-62")
    @Test
    void onlyTechniciansGetTickets() throws Exception {
        bike("TK-1", BikeState.AVAILABLE, 80);
        long id = idOf(open("tk-rui@ua.pt", Role.OPERATOR, "TK-1"));

        assign(id, TIAGO)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(TicketService.NOT_TECHNICIAN));
        assign(id, "tk-nobody@ua.pt").andExpect(status().isNotFound());
        assign(999_999L, SOFIA).andExpect(status().isNotFound());
        assign(id, "not-an-email").andExpect(status().isBadRequest());
    }

    @Requirement("PDP-62")
    @Test
    void theOperatorListsTicketsByStatus() throws Exception {
        bike("TK-1", BikeState.AVAILABLE, 80);
        bike("TK-2", BikeState.AVAILABLE, 80);
        long first = idOf(open("tk-rui@ua.pt", Role.OPERATOR, "TK-1"));
        idOf(open("tk-rui@ua.pt", Role.OPERATOR, "TK-2"));
        assign(first, SOFIA).andExpect(status().isOk());
        close(first, SOFIA).andExpect(status().isOk());

        assertThat(codes(list("OPEN"))).containsExactly("TK-2");
        assertThat(codes(list("CLOSED"))).containsExactly("TK-1");
        assertThat(codes(list(null))).containsExactlyInAnyOrder("TK-1", "TK-2");
    }

    // --- retire and reactivate (US-18) with an open ticket ---

    @Requirement("PDP-62")
    @Test
    void aRetiredEBikeWithAnOpenTicketIsReactivatedInMaintenance() throws Exception {
        bike("TK-1", BikeState.AVAILABLE, 80);
        long id = idOf(open("tk-rui@ua.pt", Role.OPERATOR, "TK-1"));
        assign(id, SOFIA).andExpect(status().isOk());
        long bikeId = bikeRepository.findByCode("TK-1").orElseThrow().getId();

        fleet("retire", bikeId).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("RETIRED"));
        fleet("reactivate", bikeId).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("MAINTENANCE"));
        mvc.perform(get("/api/hubs/{id}/bikes", hub.getId())).andExpect(jsonPath("$").isEmpty());

        close(id, SOFIA).andExpect(status().isOk());
        assertThat(state("TK-1")).isEqualTo(BikeState.AVAILABLE);
    }

    @Requirement("PDP-62")
    @Test
    void aTicketClosedWhileTheEBikeIsRetiredKeepsItRetired() throws Exception {
        bike("TK-1", BikeState.AVAILABLE, 80);
        long id = idOf(open("tk-rui@ua.pt", Role.OPERATOR, "TK-1"));
        assign(id, SOFIA).andExpect(status().isOk());
        long bikeId = bikeRepository.findByCode("TK-1").orElseThrow().getId();
        fleet("retire", bikeId).andExpect(status().isOk());

        close(id, SOFIA).andExpect(status().isOk());

        assertThat(state("TK-1")).isEqualTo(BikeState.RETIRED);
        fleet("reactivate", bikeId).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("AVAILABLE"));
    }

    @Requirement("PDP-62")
    @Test
    void theEndpointsAreDocumentedInOpenApi() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/operator/tickets'].post").exists())
                .andExpect(jsonPath("$.paths['/api/operator/tickets'].get").exists())
                .andExpect(jsonPath("$.paths['/api/operator/tickets/{id}/technician'].put").exists())
                .andExpect(jsonPath("$.paths['/api/technician/tickets'].get").exists())
                .andExpect(jsonPath("$.paths['/api/technician/tickets/{id}/close'].post").exists());
    }

    // --- helpers ---

    private void account(String email, Role role) {
        userRepository.save(new AppUser(email, "unused", role, UserProfile.STAFF));
    }

    private void bike(String code, BikeState state, int battery) {
        // an e-bike in use is not parked at any hub (V4 check)
        bikeRepository.save(new Bike(code, BikeType.E_BIKE, state, battery, state == BikeState.IN_USE ? null : hub));
    }

    private BikeState state(String code) {
        return bikeRepository.findByCode(code).orElseThrow().getState();
    }

    private static String body(String code) {
        return """
                {"bikeCode": "%s", "type": "REPAIR", "severity": "CRITICAL"}""".formatted(code);
    }

    private ResultActions open(String email, Role role, String code) throws Exception {
        return mvc.perform(post("/api/operator/tickets").header(HttpHeaders.AUTHORIZATION, bearer(email, role))
                .contentType(MediaType.APPLICATION_JSON).content(body(code)));
    }

    private ResultActions assign(long id, String technician) throws Exception {
        return mvc.perform(put("/api/operator/tickets/{id}/technician", id)
                .header(HttpHeaders.AUTHORIZATION, bearer("tk-rui@ua.pt", Role.OPERATOR))
                .contentType(MediaType.APPLICATION_JSON).content("{\"technicianEmail\": \"%s\"}".formatted(technician)));
    }

    private ResultActions close(long id, String technician) throws Exception {
        return mvc.perform(post("/api/technician/tickets/{id}/close", id)
                .header(HttpHeaders.AUTHORIZATION, bearer(technician, Role.TECHNICIAN)));
    }

    private ResultActions fleet(String action, long bikeId) throws Exception {
        return mvc.perform(post("/api/operator/bikes/{id}/" + action, bikeId)
                .header(HttpHeaders.AUTHORIZATION, bearer("tk-rui@ua.pt", Role.OPERATOR)));
    }

    private String list(String status) throws Exception {
        var request = get("/api/operator/tickets").header(HttpHeaders.AUTHORIZATION, bearer("tk-rui@ua.pt", Role.OPERATOR));
        if (status != null) {
            request = request.param("status", status);
        }
        return mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private static List<String> codes(String json) {
        return JsonPath.read(json, "$[*].bikeCode");
    }

    private static long idOf(ResultActions result) throws Exception {
        String response = result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    private String bearer(String email, Role role) {
        return "Bearer " + tokens.issueToken(new AppUser(email, "unused", role, UserProfile.STAFF)).accessToken();
    }
}
