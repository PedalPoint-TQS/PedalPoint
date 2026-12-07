package tqs.ua.pedalpoint.backend.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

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
import tqs.ua.pedalpoint.backend.ticket.MaintenanceTicket;
import tqs.ua.pedalpoint.backend.ticket.OpenTicketRequest;
import tqs.ua.pedalpoint.backend.ticket.TicketProperties;
import tqs.ua.pedalpoint.backend.ticket.TicketRepository;
import tqs.ua.pedalpoint.backend.ticket.TicketService;
import tqs.ua.pedalpoint.backend.ticket.TicketSeverity;
import tqs.ua.pedalpoint.backend.ticket.TicketType;
import tqs.ua.pedalpoint.backend.user.AppUserRepository;

/**
 * Step definitions for features/us25_open_assign_tickets.feature, us26_resolve_tickets.feature and
 * us27_sla_breach.feature (PDP-62). The actions of the scenario (When) go through the API with the token of the
 * logged-in user; the tickets of the set-up steps (Given) are created through the service or the repository.
 */
public class TicketSteps {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    /** Hub where the e-bikes of the table of tickets are parked. */
    private static final String TICKETS_HUB = "Biblioteca";

    private final MockMvc mvc;
    private final HttpSteps http;
    private final RoleAccessSteps login;
    private final TicketService ticketService;
    private final TicketRepository ticketRepository;
    private final TicketProperties ticketProperties;
    private final BikeRepository bikeRepository;
    private final HubRepository hubRepository;
    private final AppUserRepository userRepository;
    private final JwtTokenService tokens;

    /** The ticket the scenario talks about ("the ticket"): the last one opened. */
    private Long ticketId;

    public TicketSteps(MockMvc mvc, HttpSteps http, RoleAccessSteps login, TicketService ticketService,
            TicketRepository ticketRepository, TicketProperties ticketProperties, BikeRepository bikeRepository,
            HubRepository hubRepository, AppUserRepository userRepository, JwtTokenService tokens) {
        this.mvc = mvc;
        this.http = http;
        this.login = login;
        this.ticketService = ticketService;
        this.ticketRepository = ticketRepository;
        this.ticketProperties = ticketProperties;
        this.bikeRepository = bikeRepository;
        this.hubRepository = hubRepository;
        this.userRepository = userRepository;
        this.tokens = tokens;
    }

    /** Tickets refer to e-bikes, so they go before the bookings (4000), the trips (5000) and the e-bikes (10000). */
    @Before(order = 3_000)
    public void noTickets() {
        ticketRepository.deleteAll();
        ticketId = null;
    }

    /** The scenarios log in with the same accounts, so the accounts of earlier scenarios are removed. */
    @Before(value = "@PDP-62", order = 5_001)
    public void noAccounts() {
        userRepository.deleteAll();
    }

    // --- Given ---

    @Given("the SLA deadlines are:")
    public void theSlaDeadlinesAre(DataTable table) {
        for (Map<String, String> row : table.asMaps()) {
            TicketSeverity severity = TicketSeverity.valueOf(row.get("severity"));
            Duration deadline = Duration.ofHours(Long.parseLong(row.get("deadline").replace(" hours", "").trim()));
            assertThat(ticketProperties.deadlineFor(severity)).as("configured deadline of %s", severity)
                    .isEqualTo(deadline);
        }
    }

    @Given("I opened a ticket of type {string} with severity {string} for the e-bike {string}")
    public void iOpenedATicket(String type, String severity, String code) throws Exception {
        iOpenATicket(type, severity, code);
        assertThat(http.status()).isEqualTo(201);
    }

    @Given("a ticket of type {string} with severity {string} is open for {string} and assigned to {string}")
    public void aTicketIsOpenAndAssigned(String type, String severity, String code, String technician) {
        ticketId = ticketService.open(new OpenTicketRequest(code, TicketType.valueOf(type),
                TicketSeverity.valueOf(severity), null)).id();
        ticketService.assign(ticketId, technician);
    }

    /** One e-bike per ticket, named after the ticket, so the order of the list can be read from the e-bike codes. */
    @Given("these tickets are assigned to {string}:")
    public void theseTicketsAreAssignedTo(String technician, DataTable table) {
        Hub hub = hubRepository.findByName(TICKETS_HUB).orElseThrow();
        for (Map<String, String> row : table.asMaps()) {
            TicketSeverity severity = TicketSeverity.valueOf(row.get("severity"));
            Instant deadline = instant(row.get("deadline"));
            Bike bike = bikeRepository.save(
                    new Bike(row.get("ticket"), BikeType.E_BIKE, BikeState.MAINTENANCE, 80, hub));
            MaintenanceTicket ticket = new MaintenanceTicket(bike, TicketType.REPAIR, severity, null,
                    deadline.minus(ticketProperties.deadlineFor(severity)), deadline);
            ticket.assignTo(technician);
            ticketRepository.save(ticket);
        }
    }

    @Given("I closed the ticket")
    public void iClosedTheTicket() throws Exception {
        iCloseTheTicket();
        assertThat(http.status()).isEqualTo(200);
    }

    // --- When ---

    @When("I open a ticket of type {string} with severity {string} for the e-bike {string}")
    public void iOpenATicket(String type, String severity, String code) throws Exception {
        String body = """
                {"bikeCode": "%s", "type": "%s", "severity": "%s"}""".formatted(code, type, severity);
        MvcResult result = mvc.perform(post("/api/operator/tickets").header(HttpHeaders.AUTHORIZATION, login.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
        http.remember(result);
        if (result.getResponse().getStatus() == 201) {
            ticketId = ((Number) JsonPath.read(http.body(), "$.id")).longValue();
        }
    }

    @When("I assign the ticket to {string}")
    public void iAssignTheTicketTo(String technician) throws Exception {
        String body = """
                {"technicianEmail": "%s"}""".formatted(technician);
        http.remember(mvc.perform(put("/api/operator/tickets/{id}/technician", currentTicket())
                .header(HttpHeaders.AUTHORIZATION, login.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn());
    }

    @When("I list my tickets")
    public void iListMyTickets() throws Exception {
        http.remember(mvc.perform(get("/api/technician/tickets").header(HttpHeaders.AUTHORIZATION, login.bearer()))
                .andReturn());
    }

    @When("I list the open tickets")
    public void iListTheOpenTickets() throws Exception {
        http.remember(mvc.perform(get("/api/operator/tickets").param("status", "OPEN")
                .header(HttpHeaders.AUTHORIZATION, login.bearer())).andReturn());
    }

    @When("I close the ticket")
    public void iCloseTheTicket() throws Exception {
        close(currentTicket());
    }

    @When("I close the ticket of type {string} for {string}")
    public void iCloseTheTicketOfTypeFor(String type, String code) throws Exception {
        Long bikeId = bikeRepository.findByCode(code).orElseThrow().getId();
        // getId() of the lazy e-bike does not need a session
        Long id = ticketRepository.findAll().stream()
                .filter(ticket -> ticket.isOpen() && ticket.getType() == TicketType.valueOf(type)
                        && ticket.getBike().getId().equals(bikeId))
                .map(MaintenanceTicket::getId).findFirst().orElseThrow();
        close(id);
    }

    // --- Then ---

    @Then("the ticket is open with the SLA deadline {string}")
    public void theTicketIsOpenWithTheSlaDeadline(String deadline) throws Exception {
        assertThat(http.status()).isEqualTo(201);
        assertThat(json("$.status")).isEqualTo("OPEN");
        assertThat(Instant.parse(json("$.slaDeadline"))).isEqualTo(instant(deadline));
    }

    @Then("the ticket is rejected with the message {string}")
    public void theTicketIsRejectedWithTheMessage(String message) throws Exception {
        assertProblem(409, message);
    }

    @Then("the ticket is in the ticket list of {string}")
    public void theTicketIsInTheTicketListOf(String technician) throws Exception {
        assertThat(http.status()).isEqualTo(200);
        String bearer = "Bearer " + tokens.issueToken(userRepository.findByEmail(technician).orElseThrow())
                .accessToken();
        String list = mvc.perform(get("/api/technician/tickets").header(HttpHeaders.AUTHORIZATION, bearer))
                .andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(list, "$[*].id");
        assertThat(ids).extracting(Number::longValue).containsExactly(currentTicket());
    }

    @Then("the assignment is rejected with the message {string}")
    public void theAssignmentIsRejectedWithTheMessage(String message) throws Exception {
        assertProblem(409, message);
    }

    @Then("the tickets are listed in the order {string}")
    public void theTicketsAreListedInTheOrder(String order) throws Exception {
        assertThat(http.status()).isEqualTo(200);
        List<String> expected = Arrays.stream(order.split(",")).map(String::trim).toList();
        List<String> listed = JsonPath.read(http.body(), "$[*].bikeCode");
        assertThat(listed).containsExactlyElementsOf(expected);
    }

    @Then("the ticket is closed at {string}")
    public void theTicketIsClosedAt(String time) throws Exception {
        assertThat(http.status()).isEqualTo(200);
        assertThat(json("$.status")).isEqualTo("CLOSED");
        assertThat(Instant.parse(json("$.closedAt"))).isEqualTo(instant(time));
    }

    @Then("the closing is rejected with status {int} and the message {string}")
    public void theClosingIsRejected(int status, String message) throws Exception {
        assertProblem(status, message);
    }

    @Then("the ticket of {string} is marked as out of the SLA")
    public void theTicketIsMarkedAsOutOfTheSla(String code) throws Exception {
        assertThat(outOfSla(code)).isTrue();
    }

    @Then("the ticket of {string} is not marked as out of the SLA")
    public void theTicketIsNotMarkedAsOutOfTheSla(String code) throws Exception {
        assertThat(outOfSla(code)).isFalse();
    }

    @Then("the ticket counts as an SLA breach")
    public void theTicketCountsAsAnSlaBreach() throws Exception {
        assertThat(http.status()).isEqualTo(200);
        assertThat((Boolean) JsonPath.read(http.body(), "$.slaBreached")).isTrue();
    }

    @Then("the ticket does not count as an SLA breach")
    public void theTicketDoesNotCountAsAnSlaBreach() throws Exception {
        assertThat(http.status()).isEqualTo(200);
        assertThat((Boolean) JsonPath.read(http.body(), "$.slaBreached")).isFalse();
    }

    // --- helpers ---

    private void close(Long id) throws Exception {
        http.remember(mvc.perform(post("/api/technician/tickets/{id}/close", id)
                .header(HttpHeaders.AUTHORIZATION, login.bearer())).andReturn());
    }

    private boolean outOfSla(String code) throws Exception {
        assertThat(http.status()).isEqualTo(200);
        List<Boolean> marks = JsonPath.read(http.body(), "$[?(@.bikeCode == '" + code + "')].outOfSla");
        assertThat(marks).as("open tickets of %s", code).hasSize(1);
        return marks.get(0);
    }

    private Long currentTicket() {
        assertThat(ticketId).as("no ticket was opened in this scenario").isNotNull();
        return ticketId;
    }

    private void assertProblem(int status, String message) throws Exception {
        assertThat(http.status()).isEqualTo(status);
        assertThat(json("$.detail")).isEqualTo(message);
    }

    private String json(String path) throws Exception {
        return JsonPath.read(http.body(), path);
    }

    private static Instant instant(String time) {
        return LocalDateTime.parse(time, TIME).toInstant(ZoneOffset.UTC);
    }
}
