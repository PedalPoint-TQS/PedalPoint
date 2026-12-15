package tqs.ua.pedalpoint.backend.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import tqs.ua.pedalpoint.backend.TestcontainersConfiguration;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.trip.TripRepository;
import tqs.ua.pedalpoint.backend.trip.TripStatus;
import tqs.ua.pedalpoint.backend.user.AppUserRepository;

/** PDP-53: the demo data is loaded at startup, fits the hubs, can be used to log in and is not duplicated. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "pedalpoint.demo.enabled=true",
        "pedalpoint.demo.password=" + DemoDataIT.PASSWORD })
@AutoConfigureMockMvc
class DemoDataIT {

    static final String PASSWORD = "Demo-only-pass-1";

    @Autowired
    private DemoDataService service;
    @Autowired
    private HubRepository hubs;
    @Autowired
    private BikeRepository bikes;
    @Autowired
    private AppUserRepository users;
    @Autowired
    private TripRepository trips;
    @Autowired
    private MockMvc mvc;

    @Requirement("PDP-53")
    @Test
    void startupLoadsTheDemoDataAndRunningAgainAddsNothing() {
        long hubCount = hubs.count();
        long bikeCount = bikes.count();
        long userCount = users.count();
        long tripCount = trips.count();
        assertThat(hubCount).isEqualTo(5);
        assertThat(bikeCount).isEqualTo(8 + 63);
        assertThat(userCount).isEqualTo(4 + 50);
        assertThat(trips.countByUserEmailAndStatus(DemoDataService.CLIENT_EMAIL, TripStatus.ENDED))
                .isEqualTo(DemoDataService.HISTORY_TRIPS);

        service.seed();

        assertThat(hubs.count()).isEqualTo(hubCount);
        assertThat(bikes.count()).isEqualTo(bikeCount);
        assertThat(users.count()).isEqualTo(userCount);
        assertThat(trips.count()).isEqualTo(tripCount);
    }

    @Requirement("PDP-53")
    @Test
    void everyHubHasRoomForItsBikesAndAtLeastOneFreeDock() {
        for (Hub hub : hubs.findAll()) {
            long docked = bikes.countByHubIdAndStateNot(hub.getId(), BikeState.RETIRED);
            assertThat(docked).as(hub.getName()).isLessThan(hub.getCapacity());
        }
    }

    @Requirement("PDP-53")
    @Test
    void thereAreEnoughBookableBikesForTheLoadTest() {
        long available = bikes.findAll().stream()
                .filter(b -> b.getState() == BikeState.AVAILABLE && b.getBatteryLevel() >= 20)
                .count();
        assertThat(available).isGreaterThanOrEqualTo(50);
    }

    @Requirement("PDP-53")
    @Test
    void loadAndDemoAccountsLogInWithTheDemoPassword() throws Exception {
        for (String email : new String[] {"load-01@ua.pt", "load-50@ua.pt", "demo-operator@ua.pt"}) {
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                    .andExpect(status().isOk());
        }
    }
}
