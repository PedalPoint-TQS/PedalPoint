package tqs.ua.pedalpoint.backend.bdd;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;

import org.springframework.test.web.servlet.MvcResult;

import io.cucumber.java.en.Then;

/**
 * The last HTTP response of a scenario, shared by the step classes (they get it injected),
 * and the generic steps that check it.
 */
public class HttpSteps {

    private MvcResult last;

    void remember(MvcResult result) {
        this.last = result;
    }

    int status() {
        assertThat(last).as("no request was made in this scenario").isNotNull();
        return last.getResponse().getStatus();
    }

    String body() throws UnsupportedEncodingException {
        assertThat(last).as("no request was made in this scenario").isNotNull();
        return last.getResponse().getContentAsString();
    }

    @Then("the response status is {int}")
    public void theResponseStatusIs(int status) {
        assertThat(status()).isEqualTo(status);
    }

    @Then("the response contains {string}")
    public void theResponseContains(String text) throws UnsupportedEncodingException {
        assertThat(body()).contains(text);
    }
}
