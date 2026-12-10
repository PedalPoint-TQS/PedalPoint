package tqs.ua.pedalpoint.backend.payment;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.Test;

import tqs.ua.pedalpoint.backend.payment.PaymentGateway.GatewayResult;

class SimulatedPaymentAdapterTest {

    private static final BigDecimal AMOUNT = new BigDecimal("20.00");

    private final SimulatedPaymentAdapter gateway = new SimulatedPaymentAdapter();

    @Requirement("PDP-63")
    @Test
    void everyPaymentIsApprovedWithItsOwnReference() {
        GatewayResult hold = gateway.hold("tiago@ua.pt", AMOUNT, "deposit");
        GatewayResult charge = gateway.charge("tiago@ua.pt", AMOUNT, "overtime");

        assertThat(hold.approved()).isTrue();
        assertThat(charge.approved()).isTrue();
        assertThat(hold.reference()).startsWith("sim_").isNotEqualTo(charge.reference());
        assertThat(gateway.release(hold.reference())).isEqualTo(GatewayResult.approvedWith(hold.reference()));
    }

    @Requirement("PDP-63")
    @Test
    void onlyTheNextPaymentIsDeclined() {
        gateway.declineNextPayment();

        assertThat(gateway.hold("tiago@ua.pt", AMOUNT, "deposit")).isEqualTo(GatewayResult.declined());
        assertThat(gateway.hold("tiago@ua.pt", AMOUNT, "deposit").approved()).isTrue();
    }

    @Requirement("PDP-63")
    @Test
    void aDeclinedChargeAndAResetWork() {
        gateway.declineNextPayment();
        assertThat(gateway.charge("tiago@ua.pt", AMOUNT, "overtime").approved()).isFalse();

        gateway.declineNextPayment();
        gateway.reset();
        assertThat(gateway.charge("tiago@ua.pt", AMOUNT, "overtime").approved()).isTrue();
    }
}
