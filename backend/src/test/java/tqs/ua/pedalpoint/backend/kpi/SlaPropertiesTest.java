package tqs.ua.pedalpoint.backend.kpi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The availability target of the SLA must be a share greater than 0 and at most 1: a typo stops the startup. */
class SlaPropertiesTest {

    @Requirement("PDP-460")
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "0", "-0.1", "1.01", "90" })
    void anInvalidTargetIsRejected(BigDecimal target) {
        assertThatThrownBy(() -> new SlaProperties(target)).isInstanceOf(IllegalArgumentException.class);
    }

    @Requirement("PDP-460")
    @Test
    void aTargetUpToOneIsAccepted() {
        assertThat(new SlaProperties(BigDecimal.ONE).availabilityTarget()).isEqualByComparingTo("1");
    }
}
