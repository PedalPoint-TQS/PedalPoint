package tqs.ua.pedalpoint.backend.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import tqs.ua.pedalpoint.backend.user.AppUser;
import tqs.ua.pedalpoint.backend.user.AppUserRepository;
import tqs.ua.pedalpoint.backend.user.Role;
import tqs.ua.pedalpoint.backend.user.UserProfile;

/** Step definitions for features/role_access.feature (PDP-36). Accounts are synthetic test data. */
public class RoleAccessSteps {

    private static final String PASSWORD = "Secret123!";
    private static final String ADMIN_EMAIL = "admin@ua.pt";

    private final MockMvc mvc;
    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final HttpSteps http;

    private String bearer;

    public RoleAccessSteps(MockMvc mvc, AppUserRepository userRepository, PasswordEncoder passwordEncoder,
            HttpSteps http) {
        this.mvc = mvc;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.http = http;
    }

    @Before("@PDP-36")
    public void noAccounts() {
        userRepository.deleteAll();
    }

    // --- Given ---

    @Given("I am logged in as {string} with role {string}")
    public void iAmLoggedInAs(String email, String role) throws Exception {
        anAccountExistsWithRole(email, role);
        bearer = logIn(email);
    }

    @Given("I am logged in as an admin")
    public void iAmLoggedInAsAnAdmin() throws Exception {
        iAmLoggedInAs(ADMIN_EMAIL, Role.ADMIN.name());
    }

    @Given("an account exists for {string}")
    public void anAccountExistsFor(String email) {
        anAccountExistsWithRole(email, Role.USER.name());
    }

    @Given("an account exists for {string} with role {string}")
    public void anAccountExistsWithRole(String email, String role) {
        // a scenario may log in with an account its Background already created: keep it and set the role
        AppUser user = userRepository.findByEmail(email).orElseGet(
                () -> new AppUser(email, passwordEncoder.encode(PASSWORD), Role.valueOf(role), UserProfile.STUDENT));
        user.changeRole(Role.valueOf(role));
        userRepository.save(user);
    }

    // --- When ---

    @When("I call GET {word} without a token")
    public void iCallGetWithoutAToken(String path) throws Exception {
        http.remember(mvc.perform(get(path)).andReturn());
    }

    @When("I call GET {word}")
    public void iCallGet(String path) throws Exception {
        http.remember(mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, bearer())).andReturn());
    }

    @When("I change the role of {string} to {string}")
    public void iChangeTheRoleOf(String email, String role) throws Exception {
        Long id = userRepository.findByEmail(email).orElseThrow().getId();
        http.remember(mvc.perform(patch("/api/admin/users/{id}/role", id)
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\": \"%s\"}".formatted(role))).andReturn());
    }

    // --- Then ---

    @Then("{string} has role {string}")
    public void hasRole(String email, String role) {
        assertThat(http.status()).isEqualTo(200);
        assertThat(userRepository.findByEmail(email).orElseThrow().getRole()).isEqualTo(Role.valueOf(role));
    }

    // --- helpers ---

    private String logIn(String email) throws Exception {
        String body = """
                {"email": "%s", "password": "%s"}""".formatted(email, PASSWORD);
        String response = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(response, "$.accessToken");
    }

    /** Authorization header of the user logged in in this scenario; other step classes use it for their calls. */
    String bearer() {
        assertThat(bearer).as("no user is logged in in this scenario").isNotNull();
        return bearer;
    }
}
