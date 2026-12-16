package tqs.ua.pedalpoint.backend.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import io.cucumber.datatable.DataTable;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeType;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.kpi.SlaProperties;
import tqs.ua.pedalpoint.backend.ticket.MaintenanceTicket;
import tqs.ua.pedalpoint.backend.ticket.TicketRepository;
import tqs.ua.pedalpoint.backend.ticket.TicketSeverity;
import tqs.ua.pedalpoint.backend.ticket.TicketType;
import tqs.ua.pedalpoint.backend.trip.Trip;
import tqs.ua.pedalpoint.backend.trip.TripRepository;

/**
 * Step definitions for features/us33_kpis.feature (US-33, PDP-460). The state history, trips and tickets of the
 * Given steps are stored through the repositories with the times of the tables; the KPIs are read through the API
 * (GET /api/client/kpis) with the token of the logged-in user. Trips, tickets and e-bikes (with their history) are
 * removed before every scenario by TripSteps, TicketSteps and AvailableBikesSteps.
 */
public class KpiSteps {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String KPIS = "/api/client/kpis";
    private static final String RIDER = "kpi-rider@ua.pt";

    private final MockMvc mvc;
    private final HttpSteps http;
    private final RoleAccessSteps login;
    private final ScenarioClock clock;
    private final SlaProperties slaProperties;
    private final BikeRepository bikeRepository;
    private final HubRepository hubRepository;
    private final TripRepository tripRepository;
    private final TicketRepository ticketRepository;
    private final JdbcTemplate jdbc;

    public KpiSteps(MockMvc mvc, HttpSteps http, RoleAccessSteps login, ScenarioClock clock, SlaProperties slaProperties,
            BikeRepository bikeRepository, HubRepository hubRepository, TripRepository tripRepository,
            TicketRepository ticketRepository, JdbcTemplate jdbc) {
        this.mvc = mvc;
        this.http = http;
        this.login = login;
        this.clock = clock;
        this.slaProperties = slaProperties;
        this.bikeRepository = bikeRepository;
        this.hubRepository = hubRepository;
        this.tripRepository = tripRepository;
        this.ticketRepository = ticketRepository;
        this.jdbc = jdbc;
    }

    // --- Given ---

    @Given("the availability target of the SLA is {int}%")
    public void theAvailabilityTargetIs(int percent) {
        assertThat(slaProperties.availabilityTarget()).as("configured availability target")
                .isEqualByComparingTo(BigDecimal.valueOf(percent).movePointLeft(2));
    }

    /**
     * The first row is the registration of the e-bike: it is saved with the clock at that time, so its first record
     * is written by the application (PDP-459). The other rows are later changes, inserted with their time.
     */
    @Given("the e-bike {string} at hub {string} had these states:")
    public void theEBikeHadTheseStates(String code, String hubName, DataTable table) {
        Hub hub = hubRepository.findByName(hubName).orElseThrow();
        List<Map<String, String>> rows = table.asMaps();
        BikeState first = BikeState.valueOf(rows.get(0).get("state"));
        Instant now = clock.instant();
        clock.set(instant(rows.get(0).get("from")));
        Bike bike = bikeRepository.save(new Bike(code, BikeType.E_BIKE, first, 80, first == BikeState.IN_USE ? null : hub));
        clock.set(now);
        BikeState previous = first;
        for (Map<String, String> row : rows.subList(1, rows.size())) {
            BikeState state = BikeState.valueOf(row.get("state"));
            jdbc.update("INSERT INTO bike_state_change (bike_id, old_state, new_state, changed_at) VALUES (?, ?, ?, ?)",
                    bike.getId(), previous.name(), state.name(), Timestamp.from(instant(row.get("from"))));
            previous = state;
        }
        // the e-bike ends in the last state of the table (an e-bike in use is not parked, V4 check)
        jdbc.update("UPDATE bike SET state = ?, hub_id = ? WHERE id = ?",
                previous.name(), previous == BikeState.IN_USE ? null : hub.getId(), bike.getId());
    }

    @Given("these trips were made with the e-bike {string} from hub {string}:")
    public void theseTripsWereMade(String code, String hubName, DataTable table) {
        Hub hub = hubRepository.findByName(hubName).orElseThrow();
        Bike bike = parkedBike(code, hub);
        for (Map<String, String> row : table.asMaps()) {
            Trip trip = new Trip(RIDER, bike, hub, instant(row.get("started at")));
            String endedAt = row.get("ended at");
            if (endedAt != null && !endedAt.isBlank()) {
                trip.end(hub, instant(endedAt));
            }
            tripRepository.save(trip);
        }
    }

    @Given("these tickets of the e-bike {string} at hub {string}:")
    public void theseTicketsOfTheEBike(String code, String hubName, DataTable table) {
        Bike bike = parkedBike(code, hubRepository.findByName(hubName).orElseThrow());
        for (Map<String, String> row : table.asMaps()) {
            Instant openedAt = instant(row.get("opened at"));
            MaintenanceTicket ticket = new MaintenanceTicket(bike, TicketType.REPAIR, TicketSeverity.NORMAL, null,
                    openedAt, openedAt.plus(Duration.ofHours(72)));
            String closedAt = row.get("closed at");
            if (closedAt != null && !closedAt.isBlank()) {
                ticket.close(instant(closedAt));
            }
            ticketRepository.save(ticket);
        }
    }

    // --- When ---

    @When("I request the KPIs from {string} to {string}")
    public void iRequestTheKpis(String from, String to) throws Exception {
        http.remember(mvc.perform(request(from, to).header(HttpHeaders.AUTHORIZATION, login.bearer())).andReturn());
    }

    @When("I request the KPIs from {string} to {string} without a token")
    public void iRequestTheKpisWithoutAToken(String from, String to) throws Exception {
        http.remember(mvc.perform(request(from, to)).andReturn());
    }

    // --- Then ---

    /** Each row is a field of the response and its value; "null" means the field is null. */
    @Then("the KPIs are:")
    public void theKpisAre(DataTable table) throws Exception {
        assertThat(http.status()).isEqualTo(200);
        String body = http.body();
        for (Map.Entry<String, String> row : table.asMap().entrySet()) {
            Object actual = JsonPath.read(body, "$." + row.getKey());
            if ("null".equals(row.getValue())) {
                assertThat(actual).as(row.getKey()).isNull();
            } else {
                assertThat(actual).as(row.getKey()).isNotNull();
                assertThat(new BigDecimal(actual.toString())).as(row.getKey())
                        .isEqualByComparingTo(new BigDecimal(row.getValue()));
            }
        }
    }

    @Then("the trips per day are:")
    public void theTripsPerDayAre(DataTable table) throws Exception {
        assertThat(http.status()).isEqualTo(200);
        List<Map<String, Object>> days = JsonPath.read(http.body(), "$.tripsPerDay");
        assertThat(days).extracting(day -> day.get("date").toString(), day -> Long.parseLong(day.get("count").toString()))
                .containsExactlyElementsOf(table.asMaps().stream()
                        .map(row -> tuple(row.get("date"), Long.parseLong(row.get("count"))))
                        .toList());
    }

    private static MockHttpServletRequestBuilder request(String from, String to) {
        return get(KPIS).param("from", from).param("to", to);
    }

    private Bike parkedBike(String code, Hub hub) {
        return bikeRepository.findByCode(code)
                .orElseGet(() -> bikeRepository.save(new Bike(code, BikeType.E_BIKE, BikeState.AVAILABLE, 80, hub)));
    }

    private static Instant instant(String time) {
        return LocalDateTime.parse(time, TIME).toInstant(ZoneOffset.UTC);
    }
}
