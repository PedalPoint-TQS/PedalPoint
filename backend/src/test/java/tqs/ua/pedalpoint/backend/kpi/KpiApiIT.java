package tqs.ua.pedalpoint.backend.kpi;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.web.servlet.MockMvc;

import tqs.ua.pedalpoint.backend.TestcontainersConfiguration;
import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeType;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.security.JwtTokenService;
import tqs.ua.pedalpoint.backend.ticket.MaintenanceTicket;
import tqs.ua.pedalpoint.backend.ticket.TicketRepository;
import tqs.ua.pedalpoint.backend.ticket.TicketSeverity;
import tqs.ua.pedalpoint.backend.ticket.TicketType;
import tqs.ua.pedalpoint.backend.trip.Trip;
import tqs.ua.pedalpoint.backend.trip.TripRepository;
import tqs.ua.pedalpoint.backend.user.AppUser;
import tqs.ua.pedalpoint.backend.user.Role;
import tqs.ua.pedalpoint.backend.user.UserProfile;

/**
 * Integration test (US-33, PDP-460): full app + real PostgreSQL (Testcontainers), so the security of /api/client/kpis,
 * the queries on the state history, trips and tickets, the JSON and the problem responses are checked together. The
 * data is in March 2020, before anything the other tests create (they use the current time), so the KPIs of that
 * period only see it. The calculations are covered by KpiCalculatorTest and the Cucumber scenarios (us33_kpis.feature).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class KpiApiIT {

    private static final String KPIS = "/api/client/kpis";
    private static final String PREFIX = "KPI-";

    private final MockMvc mvc;
    private final BikeRepository bikeRepository;
    private final HubRepository hubRepository;
    private final TripRepository tripRepository;
    private final TicketRepository ticketRepository;
    private final JwtTokenService tokens;
    private final JdbcTemplate jdbc;

    private Hub hub;

    KpiApiIT(MockMvc mvc, BikeRepository bikeRepository, HubRepository hubRepository, TripRepository tripRepository,
            TicketRepository ticketRepository, JwtTokenService tokens, JdbcTemplate jdbc) {
        this.mvc = mvc;
        this.bikeRepository = bikeRepository;
        this.hubRepository = hubRepository;
        this.tripRepository = tripRepository;
        this.ticketRepository = ticketRepository;
        this.tokens = tokens;
        this.jdbc = jdbc;
    }

    @BeforeEach
    void hub() {
        hub = hubRepository.save(new Hub("KPI IT hub", 10));
    }

    @AfterEach
    void cleanUp() {
        // trips and tickets refer to the e-bikes; the history goes with them (ON DELETE CASCADE)
        String bikesOfThisTest = "SELECT id FROM bike WHERE code LIKE '" + PREFIX + "%'";
        jdbc.update("DELETE FROM trip WHERE bike_id IN (" + bikesOfThisTest + ")");
        jdbc.update("DELETE FROM maintenance_ticket WHERE bike_id IN (" + bikesOfThisTest + ")");
        jdbc.update("DELETE FROM bike WHERE code LIKE '" + PREFIX + "%'");
        hubRepository.delete(hub);
    }

    // --- security ---

    @Requirement("PDP-460")
    @Test
    void theKpisNeedAToken() throws Exception {
        mvc.perform(get(KPIS).param("from", "2020-03-01").param("to", "2020-03-02"))
                .andExpect(status().isUnauthorized());
    }

    @Requirement("PDP-460")
    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "USER", "OPERATOR", "TECHNICIAN" })
    void otherRolesAreForbidden(Role role) throws Exception {
        mvc.perform(get(KPIS).param("from", "2020-03-01").param("to", "2020-03-02").header(HttpHeaders.AUTHORIZATION, token(role)))
                .andExpect(status().isForbidden());
    }

    @Requirement("PDP-460")
    @ParameterizedTest
    @EnumSource(value = Role.class, names = { "CLIENT_MANAGER", "ADMIN" })
    void theUniversityManagerAndTheAdminCanReadTheKpis(Role role) throws Exception {
        mvc.perform(get(KPIS).param("from", "2020-03-01").param("to", "2020-03-02").header(HttpHeaders.AUTHORIZATION, token(role)))
                .andExpect(status().isOk());
    }

    // --- KPIs ---

    @Requirement("PDP-460")
    @Test
    void theKpisComeFromTheHistoryTheTripsAndTheTicketsOfThePeriod() throws Exception {
        // in MAINTENANCE when the period starts (the last of two changes before it), then 6 h IN_USE
        Bike bike = bike(PREFIX + "001",
                "2020-02-01T08:00:00Z", BikeState.AVAILABLE,
                "2020-02-20T08:00:00Z", BikeState.MAINTENANCE,
                "2020-03-01T12:00:00Z", BikeState.AVAILABLE,
                "2020-03-02T00:00:00Z", BikeState.IN_USE,
                "2020-03-02T06:00:00Z", BikeState.AVAILABLE);
        // retired before the period: not in service
        bike(PREFIX + "002", "2020-02-01T08:00:00Z", BikeState.AVAILABLE, "2020-02-10T08:00:00Z", BikeState.RETIRED);
        trip(bike, "2020-03-01T10:00:00Z");
        trip(bike, "2020-03-01T11:00:00Z");
        trip(bike, "2020-03-03T00:00:00Z");
        // 3 h (opened before the period) and 1.5 h: 2.25 h, rounded half up
        ticket(bike, "2020-02-29T22:00:00Z", Duration.ofHours(3));
        ticket(bike, "2020-03-02T08:00:00Z", Duration.ofMinutes(90));

        mvc.perform(get(KPIS).param("from", "2020-03-01").param("to", "2020-03-02")
                        .header(HttpHeaders.AUTHORIZATION, token(Role.CLIENT_MANAGER)))
                .andExpect(status().isOk())
                // 6 h IN_USE and 12 h in MAINTENANCE of 48 h in service
                .andExpect(jsonPath("$.utilizationRate").value(0.125))
                .andExpect(jsonPath("$.availabilityRate").value(0.75))
                .andExpect(jsonPath("$.tripsPerDay.length()").value(2))
                .andExpect(jsonPath("$.tripsPerDay[0].date").value("2020-03-01"))
                .andExpect(jsonPath("$.tripsPerDay[0].count").value(2))
                .andExpect(jsonPath("$.tripsPerDay[1].date").value("2020-03-02"))
                .andExpect(jsonPath("$.tripsPerDay[1].count").value(0))
                .andExpect(jsonPath("$.meanTimeToRepairHours").value(2.3))
                // the decimals of the contract are kept in the JSON
                .andExpect(content().string(containsString("\"availabilityRate\":0.750")))
                .andExpect(content().string(containsString("\"availabilityTarget\":0.900")));
    }

    @Requirement("PDP-460")
    @Test
    void aPeriodWithoutDataHasNullRates() throws Exception {
        mvc.perform(get(KPIS).param("from", "2019-01-01").param("to", "2019-01-01")
                        .header(HttpHeaders.AUTHORIZATION, token(Role.CLIENT_MANAGER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.utilizationRate").value(nullValue()))
                .andExpect(jsonPath("$.availabilityRate").value(nullValue()))
                .andExpect(jsonPath("$.meanTimeToRepairHours").value(nullValue()))
                .andExpect(content().string(containsString("\"utilizationRate\":null")))
                .andExpect(jsonPath("$.tripsPerDay[0].count").value(0));
    }

    // --- errors ---

    @Requirement("PDP-460")
    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
        "2020-03-02, 2020-03-01, The start of the period cannot be after its end",
        "2019-02-28, 2020-02-29, The period cannot be longer than 366 days",
        "2020-13-01, 2020-03-01, ",
        "null,       2020-03-01, "
    })
    void anInvalidPeriodIsABadRequest(String from, String to, String detail) throws Exception {
        var request = get(KPIS).param("to", to).header(HttpHeaders.AUTHORIZATION, token(Role.CLIENT_MANAGER));
        if (from != null) {
            request.param("from", from);
        }
        var result = mvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        if (detail != null) {
            result.andExpect(jsonPath("$.detail").value(detail));
        }
    }

    /** An e-bike with exactly the given history (pairs of time and state), replacing the record of its creation. */
    private Bike bike(String code, Object... history) {
        BikeState last = (BikeState) history[history.length - 1];
        Bike bike = bikeRepository.save(new Bike(code, BikeType.E_BIKE, BikeState.AVAILABLE, 80, hub));
        jdbc.update("DELETE FROM bike_state_change WHERE bike_id = ?", bike.getId());
        BikeState previous = null;
        for (int i = 0; i < history.length; i += 2) {
            BikeState state = (BikeState) history[i + 1];
            jdbc.update("INSERT INTO bike_state_change (bike_id, old_state, new_state, changed_at) VALUES (?, ?, ?, ?)",
                    bike.getId(), previous == null ? null : previous.name(), state.name(),
                    Timestamp.from(Instant.parse((String) history[i])));
            previous = state;
        }
        jdbc.update("UPDATE bike SET state = ? WHERE id = ?", last.name(), bike.getId());
        return bike;
    }

    private void trip(Bike bike, String startedAt) {
        Instant start = Instant.parse(startedAt);
        Trip trip = new Trip("kpi-rider@ua.pt", bike, hub, start);
        trip.end(hub, start.plus(Duration.ofMinutes(20)));
        tripRepository.save(trip);
    }

    private void ticket(Bike bike, String openedAt, Duration repair) {
        Instant opened = Instant.parse(openedAt);
        MaintenanceTicket ticket = new MaintenanceTicket(bike, TicketType.REPAIR, TicketSeverity.NORMAL, null, opened,
                opened.plus(Duration.ofHours(72)));
        ticket.close(opened.plus(repair));
        ticketRepository.save(ticket);
    }

    private String token(Role role) {
        AppUser user = new AppUser("kpi-" + role.name().toLowerCase() + "@ua.pt", "unused", role, UserProfile.STAFF);
        return "Bearer " + tokens.issueToken(user).accessToken();
    }
}
