package tqs.ua.pedalpoint.backend.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
import tqs.ua.pedalpoint.backend.rules.UsageRuleValues;
import tqs.ua.pedalpoint.backend.rules.UsageRulesRepository;
import tqs.ua.pedalpoint.backend.rules.UsageRulesService;
import tqs.ua.pedalpoint.backend.security.JwtTokenService;
import tqs.ua.pedalpoint.backend.user.AppUser;
import tqs.ua.pedalpoint.backend.user.Role;
import tqs.ua.pedalpoint.backend.user.UserProfile;

/**
 * Integration test: full app + real PostgreSQL (Testcontainers), so the security of /api/bookings, the validation, the
 * problem responses, the overlap query and the lock on the hub are checked together. The rules are covered by
 * BookingServiceTest and the Cucumber scenarios (us05_booking.feature). Bookings start one day ahead, so the
 * scheduler (on in this context) never assigns or expires them during the test.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class BookingApiIT {

    private static final String BOOKINGS = "/api/bookings";
    private static final String PREFIX = "BK-";
    private static final String TIAGO = "booking-tiago@ua.pt";
    private static final String BEATRIZ = "booking-beatriz@ua.pt";

    private final MockMvc mvc;
    private final BookingRepository bookingRepository;
    private final BikeRepository bikeRepository;
    private final HubRepository hubRepository;
    private final UsageRulesService usageRules;
    private final UsageRulesRepository usageRulesRepository;
    private final JwtTokenService tokens;

    private Hub hub;
    private Instant start;

    BookingApiIT(MockMvc mvc, BookingRepository bookingRepository, BikeRepository bikeRepository,
            HubRepository hubRepository, UsageRulesService usageRules, UsageRulesRepository usageRulesRepository,
            JwtTokenService tokens) {
        this.mvc = mvc;
        this.bookingRepository = bookingRepository;
        this.bikeRepository = bikeRepository;
        this.hubRepository = hubRepository;
        this.usageRules = usageRules;
        this.usageRulesRepository = usageRulesRepository;
        this.tokens = tokens;
    }

    @BeforeEach
    void hubAndRules() {
        hub = hubRepository.save(new Hub("Booking IT hub", 10));
        // 2 hours, 7 days ahead, 10 minutes of grace, 20% battery, 1 active booking or trip
        usageRules.update(new UsageRuleValues(120, 7, 10, 20, 1));
        start = Instant.now().truncatedTo(ChronoUnit.MINUTES).plus(Duration.ofDays(1));
    }

    @AfterEach
    void cleanUp() {
        bookingRepository.deleteAll();
        bikeRepository.findAll().stream().filter(bike -> bike.getCode().startsWith(PREFIX))
                .forEach(bikeRepository::delete);
        hubRepository.delete(hub);
        usageRulesRepository.deleteAll();
    }

    // --- security and documentation ---

    @Requirement("PDP-41")
    @Test
    void everyBookingEndpointNeedsAToken() throws Exception {
        mvc.perform(post(BOOKINGS).contentType(MediaType.APPLICATION_JSON).content(body(hub.getId(), start, 60)))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(BOOKINGS)).andExpect(status().isUnauthorized());
        mvc.perform(delete(BOOKINGS + "/1")).andExpect(status().isUnauthorized());
    }

    @Requirement("PDP-41")
    @Test
    void everyBookingEndpointIsDocumentedInOpenApi() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/bookings'].post.summary").isNotEmpty())
                .andExpect(jsonPath("$.paths['/api/bookings'].post.responses['409']").exists())
                .andExpect(jsonPath("$.paths['/api/bookings'].get.summary").isNotEmpty())
                .andExpect(jsonPath("$.paths['/api/bookings/{id}'].delete.summary").isNotEmpty())
                .andExpect(jsonPath("$.paths['/api/bookings/{id}'].delete.responses['403']").exists());
    }

    // --- create, list mine, cancel ---

    @Requirement("PDP-41")
    @Test
    void aUserBooksSeesTheBookingAndCancelsIt() throws Exception {
        bike("BK-1", 80);

        long id = idOf(book(TIAGO, hub.getId(), start, 60)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.hub").value("Booking IT hub"))
                .andExpect(jsonPath("$.bikeType").value("E_BIKE"))
                .andExpect(jsonPath("$.startAt").value(start.toString()))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.assignedBike").isEmpty()));

        mvc.perform(get(BOOKINGS).header(HttpHeaders.AUTHORIZATION, bearer(TIAGO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(id));

        mvc.perform(delete(BOOKINGS + "/{id}", id).header(HttpHeaders.AUTHORIZATION, bearer(TIAGO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(bookingRepository.findById(id).orElseThrow().getStatus()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Requirement("PDP-41")
    @Test
    void usersOnlySeeTheirOwnBookings() throws Exception {
        bike("BK-1", 80);
        bike("BK-2", 80);
        book(BEATRIZ, hub.getId(), start, 60).andExpect(status().isCreated());

        mvc.perform(get(BOOKINGS).header(HttpHeaders.AUTHORIZATION, bearer(TIAGO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    // --- 400 / 404 / 409 / 403 ---

    @Requirement("PDP-41")
    @Test
    void aPeriodInThePastIsABadRequest() throws Exception {
        bike("BK-1", 80);

        book(TIAGO, hub.getId(), Instant.now().minus(Duration.ofHours(1)), 60)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The booking must start in the future"));
    }

    @Requirement("PDP-41")
    @Test
    void aMissingFieldIsABadRequest() throws Exception {
        mvc.perform(post(BOOKINGS).header(HttpHeaders.AUTHORIZATION, bearer(TIAGO))
                .contentType(MediaType.APPLICATION_JSON).content("{\"bikeType\":\"E_BIKE\"}"))
                .andExpect(status().isBadRequest());
    }

    @Requirement("PDP-41")
    @Test
    void anUnknownHubIsNotFound() throws Exception {
        book(TIAGO, 999_999L, start, 60).andExpect(status().isNotFound());
    }

    @Requirement("PDP-41")
    @Test
    void whenNoEBikeIsFreeForThePeriodTheBookingIsAConflict() throws Exception {
        bike("BK-1", 80);
        book(BEATRIZ, hub.getId(), start, 60).andExpect(status().isCreated());

        book(TIAGO, hub.getId(), start.plus(Duration.ofMinutes(30)), 60)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("No e-bikes of this type are free at this hub for this period"));
    }

    @Requirement("PDP-41")
    @Test
    void aSecondActiveBookingIsAConflict() throws Exception {
        bike("BK-1", 80);
        bike("BK-2", 80);
        book(TIAGO, hub.getId(), start, 60).andExpect(status().isCreated());

        book(TIAGO, hub.getId(), start.plus(Duration.ofHours(3)), 60)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("You already have an active booking or trip"));
    }

    @Requirement("PDP-41")
    @Test
    void onlyTheOwnerCanCancelAndOnlyOnce() throws Exception {
        bike("BK-1", 80);
        long id = idOf(book(TIAGO, hub.getId(), start, 60).andExpect(status().isCreated()));

        mvc.perform(delete(BOOKINGS + "/{id}", id).header(HttpHeaders.AUTHORIZATION, bearer(BEATRIZ)))
                .andExpect(status().isForbidden());
        mvc.perform(delete(BOOKINGS + "/{id}", 999_999L).header(HttpHeaders.AUTHORIZATION, bearer(TIAGO)))
                .andExpect(status().isNotFound());
        mvc.perform(delete(BOOKINGS + "/{id}", id).header(HttpHeaders.AUTHORIZATION, bearer(TIAGO)))
                .andExpect(status().isOk());
        mvc.perform(delete(BOOKINGS + "/{id}", id).header(HttpHeaders.AUTHORIZATION, bearer(TIAGO)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Only a confirmed booking can be cancelled"));
    }

    // --- concurrency: the lock on the hub ---

    @Requirement("PDP-41")
    @Test
    void usersBookingTheLastEBikeAtTheSameTimeGetOnlyOneBooking() throws Exception {
        bike("BK-1", 80);
        int users = 6;
        CountDownLatch ready = new CountDownLatch(users);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(users);
        try {
            List<Future<Integer>> statuses = new ArrayList<>();
            for (int i = 0; i < users; i++) {
                String email = "booking-user" + i + "@ua.pt";
                Callable<Integer> booking = () -> {
                    ready.countDown();
                    go.await();
                    return book(email, hub.getId(), start, 60).andReturn().getResponse().getStatus();
                };
                statuses.add(pool.submit(booking));
            }
            ready.await();
            go.countDown();

            List<Integer> results = new ArrayList<>();
            for (Future<Integer> status : statuses) {
                results.add(status.get());
            }
            assertThat(results).containsOnlyOnce(201);
            assertThat(results).filteredOn(code -> code != 201).containsOnly(409);
            assertThat(bookingRepository.countOverlapping(hub.getId(), BikeType.E_BIKE, BookingStatus.CONFIRMED,
                    start, start.plus(Duration.ofHours(1)))).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    // --- helpers ---

    private Bike bike(String code, int battery) {
        return bikeRepository.save(new Bike(code, BikeType.E_BIKE, BikeState.AVAILABLE, battery, hub));
    }

    private static String body(Long hubId, Instant startAt, int minutes) {
        return "{\"hubId\":%d,\"bikeType\":\"E_BIKE\",\"startAt\":\"%s\",\"endAt\":\"%s\"}"
                .formatted(hubId, startAt, startAt.plus(Duration.ofMinutes(minutes)));
    }

    private ResultActions book(String email, Long hubId, Instant startAt, int minutes) throws Exception {
        return mvc.perform(post(BOOKINGS).header(HttpHeaders.AUTHORIZATION, bearer(email))
                .contentType(MediaType.APPLICATION_JSON).content(body(hubId, startAt, minutes)));
    }

    private static long idOf(ResultActions result) throws Exception {
        String response = result.andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    private String bearer(String email) {
        AppUser user = new AppUser(email, "unused", Role.USER, UserProfile.STUDENT);
        return "Bearer " + tokens.issueToken(user).accessToken();
    }
}
