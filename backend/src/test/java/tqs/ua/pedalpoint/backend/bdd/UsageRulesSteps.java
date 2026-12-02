package tqs.ua.pedalpoint.backend.bdd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import tqs.ua.pedalpoint.backend.rules.UsageRuleValues;
import tqs.ua.pedalpoint.backend.rules.UsageRulesRepository;
import tqs.ua.pedalpoint.backend.rules.UsageRulesService;
import tqs.ua.pedalpoint.backend.user.AppUserRepository;

/**
 * Step definitions for features/us28_usage_rules.feature (US-28, PDP-39). The feature names the rules as in the
 * specification ("maxTripDuration", "2 hours"); the API uses explicit units ("maxTripDurationMinutes": 120).
 */
public class UsageRulesSteps {

    private static final String RULES = "/api/client/usage-rules";
    private static final Pattern VALUE = Pattern.compile("(-?\\d+)\\s*(hours?|minutes?|days?|%)?");

    private final MockMvc mvc;
    private final HttpSteps http;
    private final RoleAccessSteps auth;
    private final UsageRulesService usageRules;
    private final UsageRulesRepository usageRulesRepository;
    private final AppUserRepository userRepository;

    private Integer previousValue;

    public UsageRulesSteps(MockMvc mvc, HttpSteps http, RoleAccessSteps auth, UsageRulesService usageRules,
            UsageRulesRepository usageRulesRepository, AppUserRepository userRepository) {
        this.mvc = mvc;
        this.http = http;
        this.auth = auth;
        this.usageRules = usageRules;
        this.usageRulesRepository = usageRulesRepository;
        this.userRepository = userRepository;
    }

    @Before("@PDP-39")
    public void configuredRulesAndNoAccounts() {
        usageRulesRepository.deleteAll();
        userRepository.deleteAll();
    }

    /** The rules are shared by the whole application: the other features expect the configured values. */
    @After("@PDP-39")
    public void restoreConfiguredRules() {
        usageRulesRepository.deleteAll();
    }

    @When("I read the usage rules")
    public void iReadTheUsageRules() throws Exception {
        http.remember(mvc.perform(get(RULES).header(HttpHeaders.AUTHORIZATION, auth.bearer())).andReturn());
    }

    @When("I set the usage rules to:")
    public void iSetTheUsageRulesTo(Map<String, String> rules) throws Exception {
        Map<String, Integer> body = new LinkedHashMap<>();
        rules.forEach((rule, value) -> body.put(apiField(rule), number(value)));
        putRules(body);
    }

    @When("I set the usage rule {string} to {string}")
    public void iSetTheUsageRuleTo(String rule, String value) throws Exception {
        Map<String, Integer> body = asApiFields(usageRules.current());
        previousValue = body.get(apiField(rule));
        body.put(apiField(rule), number(value));
        putRules(body);
    }

    @Then("the usage rules are:")
    public void theUsageRulesAre(Map<String, String> expected) throws Exception {
        assertThat(http.status()).isEqualTo(200);
        String json = http.body();
        expected.forEach((rule, value) -> assertThat((Integer) JsonPath.read(json, "$." + apiField(rule)))
                .as(rule).isEqualTo(number(value)));
    }

    @Then("the usage rule {string} still has its previous value")
    public void theUsageRuleStillHasItsPreviousValue(String rule) {
        assertThat(asApiFields(usageRules.current()).get(apiField(rule))).as(rule).isEqualTo(previousValue);
    }

    private void putRules(Map<String, Integer> body) throws Exception {
        String json = body.entrySet().stream()
                .map(e -> "\"%s\": %d".formatted(e.getKey(), e.getValue()))
                .collect(Collectors.joining(", ", "{", "}"));
        http.remember(mvc.perform(put(RULES).header(HttpHeaders.AUTHORIZATION, auth.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(json)).andReturn());
    }

    private static Map<String, Integer> asApiFields(UsageRuleValues values) {
        Map<String, Integer> fields = new LinkedHashMap<>();
        fields.put("maxTripDurationMinutes", values.maxTripDurationMinutes());
        fields.put("maxBookingAdvanceDays", values.maxBookingAdvanceDays());
        fields.put("bookingGraceMinutes", values.bookingGraceMinutes());
        fields.put("minBatteryToUse", values.minBatteryToUse());
        fields.put("maxActiveBookings", values.maxActiveBookings());
        return fields;
    }

    /** Only the trip duration is named without its unit in the feature. */
    private static String apiField(String rule) {
        return "maxTripDuration".equals(rule) ? "maxTripDurationMinutes" : rule;
    }

    /** "2 hours" is 120 (minutes); "90 minutes", "7 days", "20%" and "1" are the number itself. */
    private static int number(String value) {
        Matcher m = VALUE.matcher(value.trim());
        assertThat(m.matches()).as("rule value \"%s\"", value).isTrue();
        int n = Integer.parseInt(m.group(1));
        return m.group(2) != null && m.group(2).startsWith("hour") ? n * 60 : n;
    }
}
