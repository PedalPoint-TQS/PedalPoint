package tqs.ua.pedalpoint.backend.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import tqs.ua.pedalpoint.backend.TestcontainersConfiguration;

/**
 * Integration test (PDP-36): full app + real PostgreSQL (Testcontainers).
 * The first admin is created by AdminBootstrap from the test-only credentials below.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "pedalpoint.admin.email=" + AdminApiIT.ADMIN_EMAIL,
        "pedalpoint.admin.password=" + AdminApiIT.ADMIN_PASSWORD })
@AutoConfigureMockMvc
class AdminApiIT {

    static final String ADMIN_EMAIL = "admin@ua.pt";
    static final String ADMIN_PASSWORD = "Test-only-admin-1";
    private static final String PASSWORD = "Secret123!";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AppUserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void keepOnlyTheBootstrappedAdmin() {
        userRepository.findAll().stream()
                .filter(u -> !u.getEmail().equals(ADMIN_EMAIL))
                .forEach(userRepository::delete);
    }

    private AppUser account(String email, Role role) {
        return userRepository.save(new AppUser(email, passwordEncoder.encode(PASSWORD), role, UserProfile.STUDENT));
    }

    private String token(String email, String password) throws Exception {
        String body = """
                {"email": "%s", "password": "%s"}""".formatted(email, password);
        String response = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(response, "$.accessToken");
    }

    private String tokenWithRole(Role role) throws Exception {
        String email = "test-" + role.name().toLowerCase().replace('_', '-') + "@ua.pt";
        account(email, role);
        return token(email, PASSWORD);
    }

    private String adminToken() throws Exception {
        return token(ADMIN_EMAIL, ADMIN_PASSWORD);
    }

    // --- 401 / 403 ---

    @Requirement("PDP-36")
    @Test
    void listUsers_withoutToken_returns401AsProblemDetail() throws Exception {
        mvc.perform(get("/api/admin/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, containsString("Bearer")))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.instance").value("/api/admin/users"));
    }

    @Requirement("PDP-36")
    @Test
    void listUsers_withInvalidToken_returns401() throws Exception {
        mvc.perform(get("/api/admin/users").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Requirement("PDP-36")
    @Test
    void listUsers_withUserRole_returns403AsProblemDetail() throws Exception {
        mvc.perform(get("/api/admin/users").header(HttpHeaders.AUTHORIZATION, tokenWithRole(Role.USER)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403));
    }

    /** Role rules by path. A role that passes gets 404 (no endpoint there yet), one that does not gets 403. */
    @Requirement("PDP-36")
    @ParameterizedTest(name = "{1} on {0} -> {2}")
    @CsvSource({
            "/api/admin/users,       OPERATOR,       403",
            "/api/admin/users,       CLIENT_MANAGER, 403",
            "/api/admin/users,       TECHNICIAN,     403",
            "/api/operator/x,        OPERATOR,       404",
            "/api/operator/x,        ADMIN,          404",
            "/api/operator/x,        TECHNICIAN,     403",
            "/api/operator/x,        USER,           403",
            "/api/technician/x,      TECHNICIAN,     404",
            "/api/technician/x,      OPERATOR,       404",
            "/api/technician/x,      ADMIN,          404",
            "/api/technician/x,      USER,           403",
            "/api/client/x,          CLIENT_MANAGER, 404",
            "/api/client/x,          ADMIN,          404",
            "/api/client/x,          OPERATOR,       403",
            "/api/client/x,          USER,           403" })
    void roleRulesByPath(String path, Role role, int expectedStatus) throws Exception {
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, tokenWithRole(role)))
                .andExpect(status().is(expectedStatus));
    }

    @Requirement("PDP-36")
    @Test
    void publicEndpoints_stayPublic() throws Exception {
        mvc.perform(get("/api/hubs")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    @Requirement("PDP-36")
    @Test
    void apiDocs_documentTheAdminEndpointsWithBearerAuth() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/admin/users'].get.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/admin/users/{id}/role'].patch.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/admin/users/{id}/role'].patch.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/api/admin/users/{id}/role'].patch.responses['403']").exists());
    }

    // --- 200 ---

    @Requirement("PDP-36")
    @Test
    void listUsers_asBootstrappedAdmin_returnsAccountsWithoutPasswordHash() throws Exception {
        account("ana@ua.pt", Role.USER);

        mvc.perform(get("/api/admin/users").header(HttpHeaders.AUTHORIZATION, adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].email").value(containsInAnyOrder(ADMIN_EMAIL, "ana@ua.pt")))
                .andExpect(jsonPath("$[0].role").exists())
                .andExpect(jsonPath("$[0].profile").exists())
                .andExpect(jsonPath("$[*].passwordHash").isEmpty())
                .andExpect(content().string(not(containsString("$2"))));
    }

    @Requirement("PDP-36")
    @Test
    void changeRole_asAdmin_updatesTheRoleAndTheNextTokenHasIt() throws Exception {
        AppUser rui = account("rui@ua.pt", Role.USER);

        mvc.perform(patch("/api/admin/users/{id}/role", rui.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\": \"OPERATOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("rui@ua.pt"))
                .andExpect(jsonPath("$.role").value("OPERATOR"));

        assertThat(userRepository.findByEmail("rui@ua.pt").orElseThrow().getRole()).isEqualTo(Role.OPERATOR);
        mvc.perform(get("/api/operator/x").header(HttpHeaders.AUTHORIZATION, token("rui@ua.pt", PASSWORD)))
                .andExpect(status().isNotFound()); // passes the OPERATOR rule
    }

    // --- 404 / 400 ---

    @Requirement("PDP-36")
    @Test
    void changeRole_unknownUser_returns404() throws Exception {
        mvc.perform(patch("/api/admin/users/{id}/role", 999_999)
                        .header(HttpHeaders.AUTHORIZATION, adminToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\": \"OPERATOR\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("User 999999 not found"));
    }

    @Requirement("PDP-36")
    @Test
    void changeRole_unknownRole_returns400() throws Exception {
        AppUser rui = account("rui@ua.pt", Role.USER);

        mvc.perform(patch("/api/admin/users/{id}/role", rui.getId())
                        .header(HttpHeaders.AUTHORIZATION, adminToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\": \"SUPERUSER\"}"))
                .andExpect(status().isBadRequest());

        assertThat(userRepository.findByEmail("rui@ua.pt").orElseThrow().getRole()).isEqualTo(Role.USER);
    }

    @Requirement("PDP-36")
    @Test
    void changeRole_withoutAdminRole_returns403AndChangesNothing() throws Exception {
        AppUser rui = account("rui@ua.pt", Role.USER);

        mvc.perform(patch("/api/admin/users/{id}/role", rui.getId())
                        .header(HttpHeaders.AUTHORIZATION, tokenWithRole(Role.OPERATOR))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\": \"ADMIN\"}"))
                .andExpect(status().isForbidden());

        assertThat(userRepository.findByEmail("rui@ua.pt").orElseThrow().getRole()).isEqualTo(Role.USER);
    }
}
