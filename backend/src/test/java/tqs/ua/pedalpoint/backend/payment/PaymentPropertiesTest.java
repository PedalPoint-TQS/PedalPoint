package tqs.ua.pedalpoint.backend.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Unit test of the overtime rule (US-12, R12): 45 minutes included, 0.10 EUR for each extra whole minute. */
class PaymentPropertiesTest {

    private final PaymentProperties properties =
            new PaymentProperties(new BigDecimal("20"), 45, new BigDecimal("0.1"));

    @Requirement("PDP-63")
    @ParameterizedTest(name = "{0} s -> {1} min, {2} EUR")
    @CsvSource({ "1800, 0, 0.00", "2700, 0, 0.00", "2759, 0, 0.00", "2760, 1, 0.10", "3300, 10, 1.00",
        "4200, 25, 2.50", "7200, 75, 7.50" })
    void onlyTheWholeMinutesOverTheIncludedTimeArePaid(long seconds, int minutes, String cost) {
        int overtime = properties.overtimeMinutes(Duration.ofSeconds(seconds));

        assertThat(overtime).isEqualTo(minutes);
        assertThat(properties.overtimeCost(overtime)).isEqualByComparingTo(cost);
    }

    @Requirement("PDP-63")
    @Test
    void amountsHaveTwoDecimals() {
        assertThat(properties.deposit()).isEqualTo(new BigDecimal("20.00"));
        assertThat(properties.overtimePerMinute()).isEqualTo(new BigDecimal("0.10"));
        assertThat(properties.overtimeCost(3)).isEqualTo(new BigDecimal("0.30"));
    }

    @Requirement("PDP-63")
    @Test
    void invalidValuesAreRejectedAtStartup() {
        BigDecimal price = new BigDecimal("0.10");
        assertThatThrownBy(() -> new PaymentProperties(BigDecimal.ZERO, 45, price))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PaymentProperties(null, 45, price)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PaymentProperties(BigDecimal.TEN, -1, price))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PaymentProperties(BigDecimal.TEN, 45, new BigDecimal("-0.01")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
