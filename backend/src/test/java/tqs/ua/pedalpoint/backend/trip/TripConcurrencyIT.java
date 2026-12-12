package tqs.ua.pedalpoint.backend.trip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;

import tqs.ua.pedalpoint.backend.TestcontainersConfiguration;
import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeType;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.payment.Charge;
import tqs.ua.pedalpoint.backend.payment.ChargeRepository;
import tqs.ua.pedalpoint.backend.payment.ChargeStatus;
import tqs.ua.pedalpoint.backend.payment.ChargeType;
import tqs.ua.pedalpoint.backend.payment.PaymentGateway.GatewayResult;
import tqs.ua.pedalpoint.backend.payment.SimulatedPaymentAdapter;
import tqs.ua.pedalpoint.backend.security.JwtTokenService;
import tqs.ua.pedalpoint.backend.telemetry.TelemetryHandler;
import tqs.ua.pedalpoint.backend.telemetry.TelemetryMessage;
import tqs.ua.pedalpoint.backend.user.AppUser;
import tqs.ua.pedalpoint.backend.user.Role;
import tqs.ua.pedalpoint.backend.user.UserProfile;

/**
 * PDP-470, integration test (full app + real PostgreSQL): the same trip ended twice at the same time, the payment
 * gateway called outside the database transactions, a deposit the gateway does not release, and the optimistic lock
 * of the e-bike.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class TripConcurrencyIT {

    private static final String TIAGO = "concurrency-tiago@ua.pt";
    private static final String HUB = "Concurrency IT hub";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ChargeRepository chargeRepository;
    @Autowired
    private TripRepository tripRepository;
    @Autowired
    private BikeRepository bikeRepository;
    @Autowired
    private HubRepository hubRepository;
    @Autowired
    private JwtTokenService tokens;
    @Autowired
    private TelemetryHandler telemetry;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @MockitoSpyBean
    private SimulatedPaymentAdapter gateway;

    private Hub hub;

    @BeforeEach
    void setUp() {
        hub = hubRepository.save(new Hub(HUB, 10, 43.0000, -8.0000));
        bikeRepository.save(new Bike("CC-001", BikeType.E_BIKE, BikeState.AVAILABLE, 80, hub));
    }

    @AfterEach
    void cleanUp() {
        chargeRepository.deleteAll();
        tripRepository.deleteAll();
        bikeRepository.findByCode("CC-001").ifPresent(bikeRepository::delete);
        hubRepository.delete(hub);
    }

    @Requirement("PDP-470")
    @Test
    void theSameTripEndedTwiceAtTheSameTimeEndsOnceAndChargesTheOvertimeOnce() throws Exception {
        long tripId = startedAnHourAgo();
        CountDownLatch go = new CountDownLatch(1);
        Callable<Integer> end = () -> {
            go.await();
            return end(tripId).andReturn().getResponse().getStatus();
        };
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = pool.submit(end);
            Future<Integer> second = pool.submit(end);
            go.countDown();
            List<Integer> statuses = new ArrayList<>(List.of(first.get(30, TimeUnit.SECONDS),
                    second.get(30, TimeUnit.SECONDS)));
            Collections.sort(statuses);

            assertThat(statuses).containsExactly(200, 409);
        } finally {
            pool.shutdownNow();
        }
        List<Charge> charges = chargeRepository.findAll();
        assertThat(charges).filteredOn(c -> c.getType() == ChargeType.OVERTIME).singleElement()
                .satisfies(overtime -> assertThat(overtime.getOvertimeMinutes()).isEqualTo(15));
        assertThat(charges).filteredOn(c -> c.getType() == ChargeType.DEPOSIT).singleElement()
                .satisfies(deposit -> assertThat(deposit.getStatus()).isEqualTo(ChargeStatus.RELEASED));
    }

    @Requirement("PDP-470")
    @Test
    void theGatewayIsCalledOutsideTheDatabaseTransactions() throws Exception {
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        doAnswer(call -> {
            calls.add("hold in transaction: " + TransactionSynchronizationManager.isActualTransactionActive());
            return call.callRealMethod();
        }).when(gateway).hold(anyString(), any(), anyString());
        doAnswer(call -> {
            calls.add("charge in transaction: " + TransactionSynchronizationManager.isActualTransactionActive());
            return call.callRealMethod();
        }).when(gateway).charge(anyString(), any(), anyString());
        doAnswer(call -> {
            calls.add("release in transaction: " + TransactionSynchronizationManager.isActualTransactionActive());
            return call.callRealMethod();
        }).when(gateway).release(anyString());

        long tripId = startedAnHourAgo();
        end(tripId).andExpect(status().isOk());

        assertThat(calls).containsExactly("hold in transaction: false", "charge in transaction: false",
                "release in transaction: false");
    }

    @Requirement("PDP-470")
    @Test
    void aDepositTheGatewayDoesNotReleaseStaysHeldAndTheTripStillEnds() throws Exception {
        long tripId = startedAnHourAgo();
        doReturn(GatewayResult.declined()).when(gateway).release(anyString());

        end(tripId).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ENDED"));

        assertThat(chargeRepository.findByTripIdAndTypeAndStatus(tripId, ChargeType.DEPOSIT, ChargeStatus.HELD))
                .isPresent();
    }

    @Requirement("PDP-470")
    @Test
    void anEBikeChangedByTwoTransactionsAtTheSameTimeIsNotOverwritten() {
        TransactionTemplate outer = new TransactionTemplate(transactionManager);
        TransactionTemplate inner = new TransactionTemplate(transactionManager);
        inner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        assertThatThrownBy(() -> outer.executeWithoutResult(first -> {
            Bike stale = bikeRepository.findByCode("CC-001").orElseThrow();
            // another transaction changes the e-bike and commits first
            inner.executeWithoutResult(second -> bikeRepository.findByCode("CC-001").orElseThrow()
                    .recordTelemetry(50, hub, "LOCKED", Instant.now(), 20));
            stale.recordTelemetry(90, hub, "LOCKED", Instant.now(), 20);
        })).isInstanceOf(ObjectOptimisticLockingFailureException.class);

        assertThat(bikeRepository.findByCode("CC-001").orElseThrow().getBatteryLevel()).isEqualTo(50);
    }

    @Requirement("PDP-470")
    @Test
    void anUnlockThatLosesTheRaceForTheEBikeGetsAConflict() throws Exception {
        // the e-bike is taken (and its version changes) while the gateway holds the deposit
        doAnswer(call -> {
            Object held = call.callRealMethod();
            jdbc.update("UPDATE bike SET state = 'MAINTENANCE', version = version + 1 WHERE code = 'CC-001'");
            return held;
        }).when(gateway).hold(anyString(), any(), anyString());

        unlock().andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("This e-bike is not available"));

        assertThat(tripRepository.countByUserEmailAndStatus(TIAGO, TripStatus.ACTIVE)).isZero();
        assertThat(chargeRepository.findAll()).singleElement().satisfies(deposit -> {
            assertThat(deposit.getStatus()).isEqualTo(ChargeStatus.RELEASED);
            assertThat(deposit.getTripId()).isNull();
        });
    }

    /**
     * Unlocks CC-001, moves the start 60.5 minutes back (15 whole minutes over the included 45, with a margin for the
     * clocks of the database and the app) and locks it at the hub.
     */
    private long startedAnHourAgo() throws Exception {
        String body = unlock().andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long tripId = ((Number) JsonPath.read(body, "$.id")).longValue();
        jdbc.update("UPDATE trip SET started_at = now() - interval '60 minutes 30 seconds' WHERE id = ?", tripId);
        telemetry.onTelemetry(new TelemetryMessage("CC-001", 70, HUB, "LOCKED", null));
        return tripId;
    }

    private ResultActions unlock() throws Exception {
        return mvc.perform(post("/api/trips").header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"bikeCode\": \"CC-001\"}"));
    }

    private ResultActions end(long tripId) throws Exception {
        return mvc.perform(post("/api/trips/{id}/end", tripId).header(HttpHeaders.AUTHORIZATION, bearer()));
    }

    private String bearer() {
        return "Bearer " + tokens.issueToken(new AppUser(TIAGO, "unused", Role.USER, UserProfile.STUDENT))
                .accessToken();
    }
}
