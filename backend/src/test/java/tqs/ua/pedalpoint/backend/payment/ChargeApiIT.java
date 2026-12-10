package tqs.ua.pedalpoint.backend.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import tqs.ua.pedalpoint.backend.telemetry.TelemetryHandler;
import tqs.ua.pedalpoint.backend.telemetry.TelemetryMessage;
import tqs.ua.pedalpoint.backend.trip.TripRepository;
import tqs.ua.pedalpoint.backend.user.AppUser;
import tqs.ua.pedalpoint.backend.user.Role;
import tqs.ua.pedalpoint.backend.user.UserProfile;

/**
 * Integration test: full app + real PostgreSQL (Testcontainers). The deposit held on unlock, the refused deposit that
 * survives the rollback of the unlock, the release when the trip ends and GET /api/me/charges are checked together.
 * The overtime needs a controlled clock: it is covered by ChargeServiceTest and the Cucumber scenarios (us12).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class ChargeApiIT {

    private static final String TIAGO = "charge-tiago@ua.pt";
    private static final String BEATRIZ = "charge-beatriz@ua.pt";

    private final MockMvc mvc;
    private final ChargeRepository chargeRepository;
    private final TripRepository tripRepository;
    private final BikeRepository bikeRepository;
    private final HubRepository hubRepository;
    private final JwtTokenService tokens;
    private final TelemetryHandler telemetry;
    private final SimulatedPaymentAdapter gateway;

    private Hub hub;

    ChargeApiIT(MockMvc mvc, ChargeRepository chargeRepository, TripRepository tripRepository,
            BikeRepository bikeRepository, HubRepository hubRepository, JwtTokenService tokens,
            TelemetryHandler telemetry, SimulatedPaymentAdapter gateway) {
        this.mvc = mvc;
        this.chargeRepository = chargeRepository;
        this.tripRepository = tripRepository;
        this.bikeRepository = bikeRepository;
        this.hubRepository = hubRepository;
        this.tokens = tokens;
        this.telemetry = telemetry;
        this.gateway = gateway;
    }

    @BeforeEach
    void setUp() {
        hub = hubRepository.save(new Hub("Charge IT hub", 10, 42.0000, -8.0000));
    }

    @AfterEach
    void cleanUp() {
        gateway.reset();
        chargeRepository.deleteAll();
        tripRepository.deleteAll();
        bikeRepository.findAll().stream().filter(bike -> bike.getCode().startsWith("CH-"))
                .forEach(bikeRepository::delete);
        hubRepository.delete(hub);
    }

    @Requirement("PDP-63")
    @Test
    void myChargesNeedAToken() throws Exception {
        mvc.perform(get("/api/me/charges")).andExpect(status().isUnauthorized());
    }

    @Requirement("PDP-63")
    @Test
    void unlockingHoldsTheDepositAndEndingTheTripReleasesIt() throws Exception {
        bike("CH-001");
        long tripId = tripIdOf(unlock(TIAGO, "CH-001").andExpect(status().isCreated()));

        charges(TIAGO)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("DEPOSIT"))
                .andExpect(jsonPath("$[0].amount").value(20.00))
                .andExpect(jsonPath("$[0].status").value("HELD"))
                .andExpect(jsonPath("$[0].tripId").value(tripId));

        telemetry.onTelemetry(new TelemetryMessage("CH-001", 70, "Charge IT hub", "LOCKED", null));
        mvc.perform(post("/api/trips/{id}/end", tripId).header(HttpHeaders.AUTHORIZATION, bearer(TIAGO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overtimeMinutes").value(0))
                .andExpect(jsonPath("$.overtimeCost").value(0.00));

        charges(TIAGO)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("RELEASED"))
                .andExpect(jsonPath("$[0].releasedAt").isNotEmpty());
    }

    @Requirement("PDP-63")
    @Test
    void aRefusedDepositLeavesTheEBikeParkedAndIsRecorded() throws Exception {
        bike("CH-001");
        gateway.declineNextPayment();

        unlock(TIAGO, "CH-001")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("The deposit could not be held"));

        Bike bike = bikeRepository.findByCode("CH-001").orElseThrow();
        assertThat(bike.getState()).isEqualTo(BikeState.AVAILABLE);
        assertThat(bike.getHub()).isNotNull();
        assertThat(tripRepository.countByUserEmailAndStatus(TIAGO, tqs.ua.pedalpoint.backend.trip.TripStatus.ACTIVE))
                .isZero();
        charges(TIAGO)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("DEPOSIT"))
                .andExpect(jsonPath("$[0].status").value("FAILED"))
                .andExpect(jsonPath("$[0].tripId").doesNotExist());

        // the card works again: the same e-bike can be unlocked
        unlock(TIAGO, "CH-001").andExpect(status().isCreated());
    }

    @Requirement("PDP-63")
    @Test
    void usersOnlySeeTheirOwnCharges() throws Exception {
        bike("CH-001");
        bike("CH-002");
        unlock(TIAGO, "CH-001").andExpect(status().isCreated());
        unlock(BEATRIZ, "CH-002").andExpect(status().isCreated());

        String mine = charges(TIAGO).andReturn().getResponse().getContentAsString();
        List<Number> tripIds = JsonPath.read(mine, "$[*].tripId");
        assertThat(tripIds).hasSize(1);
        assertThat(chargeRepository.findAll()).hasSize(2);
    }

    @Requirement("PDP-63")
    @Test
    void theEndpointIsDocumentedInOpenApi() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/me/charges'].get").exists());
    }

    private void bike(String code) {
        bikeRepository.save(new Bike(code, BikeType.E_BIKE, BikeState.AVAILABLE, 80, hub));
    }

    private ResultActions unlock(String email, String code) throws Exception {
        return mvc.perform(post("/api/trips").header(HttpHeaders.AUTHORIZATION, bearer(email))
                .contentType(MediaType.APPLICATION_JSON).content("{\"bikeCode\": \"" + code + "\"}"));
    }

    private ResultActions charges(String email) throws Exception {
        return mvc.perform(get("/api/me/charges").header(HttpHeaders.AUTHORIZATION, bearer(email)))
                .andExpect(status().isOk());
    }

    private static long tripIdOf(ResultActions result) throws Exception {
        return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
    }

    private String bearer(String email) {
        return "Bearer " + tokens.issueToken(new AppUser(email, "unused", Role.USER, UserProfile.STUDENT))
                .accessToken();
    }
}
