package tqs.ua.pedalpoint.backend.rules;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import tqs.ua.pedalpoint.backend.TestcontainersConfiguration;
import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeType;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.user.AppUser;
import tqs.ua.pedalpoint.backend.user.AppUserRepository;
import tqs.ua.pedalpoint.backend.user.Role;
import tqs.ua.pedalpoint.backend.user.UserProfile;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class UsageRulesApiIT {

    private static final String RULES = "/api/client/usage-rules";
    private static final String PASSWORD = "Secret123!";
    private static final String NEW_RULES = """
            {"maxTripDurationMinutes": 90, "maxBookingAdvanceDays": 3, "bookingGraceMinutes": 5,
             "minBatteryToUse": 25, "maxActiveBookings": 2}""";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AppUserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private UsageRulesRepository usageRulesRepository;

    @Autowired
    private HubRepository hubRepository;

    @Autowired
    private BikeRepository bikeRepository;

    /** The rules are shared by the whole application: put back the configured values for the other tests. */
    @AfterEach
    void restoreConfiguredRules() {
        usageRulesRepository.deleteAll();
    }

    private String tokenWithRole(Role role) throws Exception {
        String email = "rules-" + role.name().toLowerCase().replace('_', '-') + "@ua.pt";
        if (userRepository.findByEmail(email).isEmpty()) {
            userRepository.save(new AppUser(email, passwordEncoder.encode(PASSWORD), role, UserProfile.STAFF));
        }
        String body = """
                {"email": "%s", "password": "%s"}""".formatted(email, PASSWORD);
        String response = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(response, "$.accessToken");
    }

    @Requirement("PDP-39")
    @Test
    void getRules_withoutToken_returns401() throws Exception {
        mvc.perform(get(RULES))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Requirement("PDP-39")
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({ "USER, 403", "OPERATOR, 403", "TECHNICIAN, 403", "CLIENT_MANAGER, 200", "ADMIN, 200" })
    void updateRules_onlyTheUniversityManagerAndTheAdmin(Role role, int expectedStatus) throws Exception {
        mvc.perform(put(RULES).header(HttpHeaders.AUTHORIZATION, tokenWithRole(role))
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_RULES))
                .andExpect(status().is(expectedStatus));
    }

    @Requirement("PDP-39")
    @Test
    void getRules_beforeAnyChange_returnsTheValuesOfTheSpecification() throws Exception {
        mvc.perform(get(RULES).header(HttpHeaders.AUTHORIZATION, tokenWithRole(Role.CLIENT_MANAGER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxTripDurationMinutes").value(120))
                .andExpect(jsonPath("$.maxBookingAdvanceDays").value(7))
                .andExpect(jsonPath("$.bookingGraceMinutes").value(10))
                .andExpect(jsonPath("$.minBatteryToUse").value(20))
                .andExpect(jsonPath("$.maxActiveBookings").value(1));
    }

    @Requirement("PDP-39")
    @Test
    void updateRules_areStoredAndReturnedByTheNextRead() throws Exception {
        String token = tokenWithRole(Role.CLIENT_MANAGER);

        mvc.perform(put(RULES).header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_RULES))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minBatteryToUse").value(25));

        mvc.perform(get(RULES).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxTripDurationMinutes").value(90))
                .andExpect(jsonPath("$.maxBookingAdvanceDays").value(3))
                .andExpect(jsonPath("$.bookingGraceMinutes").value(5))
                .andExpect(jsonPath("$.minBatteryToUse").value(25))
                .andExpect(jsonPath("$.maxActiveBookings").value(2));
    }

    @Requirement("PDP-39")
    @Test
    void updateRules_withAnInvalidValue_returns400AndKeepsTheRules() throws Exception {
        String token = tokenWithRole(Role.CLIENT_MANAGER);
        String invalid = NEW_RULES.replace("\"minBatteryToUse\": 25", "\"minBatteryToUse\": 101");

        mvc.perform(put(RULES).header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content(invalid))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("minBatteryToUse must be between 0 and 100"));

        mvc.perform(get(RULES).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$.minBatteryToUse").value(20));
    }

    @Requirement("PDP-39")
    @Test
    void updateRules_withAMissingRule_returns400() throws Exception {
        String missing = """
                {"maxTripDurationMinutes": 90, "maxBookingAdvanceDays": 3, "bookingGraceMinutes": 5,
                 "minBatteryToUse": 25}""";

        mvc.perform(put(RULES).header(HttpHeaders.AUTHORIZATION, tokenWithRole(Role.CLIENT_MANAGER))
                        .contentType(MediaType.APPLICATION_JSON).content(missing))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Requirement("PDP-39")
    @Test
    void aNewMinimumBattery_changesTheEBikesListedToUsers() throws Exception {
        Hub hub = hubRepository.save(new Hub("Rules test hub", 5));
        bikeRepository.save(new Bike("RT-001", BikeType.E_BIKE, BikeState.AVAILABLE, 22, hub));
        try {
            mvc.perform(get("/api/hubs/{id}/bikes", hub.getId()))
                    .andExpect(jsonPath("$[0].code").value("RT-001"));

            mvc.perform(put(RULES).header(HttpHeaders.AUTHORIZATION, tokenWithRole(Role.CLIENT_MANAGER))
                            .contentType(MediaType.APPLICATION_JSON).content(NEW_RULES))
                    .andExpect(status().isOk());

            mvc.perform(get("/api/hubs/{id}/bikes", hub.getId()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isEmpty());
        } finally {
            bikeRepository.findByCode("RT-001").ifPresent(bikeRepository::delete);
            hubRepository.delete(hub);
        }
    }

    @Requirement("PDP-39")
    @Test
    void apiDocs_documentTheUsageRulesEndpointsWithBearerAuth() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/client/usage-rules'].get.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/client/usage-rules'].put.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/client/usage-rules'].put.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/api/client/usage-rules'].put.responses['403']").exists())
                .andExpect(content().string(containsString("minBatteryToUse")));
    }
}
