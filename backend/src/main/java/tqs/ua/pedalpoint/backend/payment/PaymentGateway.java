package tqs.ua.pedalpoint.backend.payment;

import java.math.BigDecimal;

/**
 * The port to the payment provider (NFR4). The services only use this interface, so the simulated adapter of I4 can be
 * replaced by a Stripe adapter (R17) without changing them.
 */
public interface PaymentGateway {

    /** Holds (pre-authorises) an amount on the customer's card, as for a deposit. */
    GatewayResult hold(String customer, BigDecimal amount, String description);

    /** Releases a hold: nothing is taken from the card. */
    GatewayResult release(String reference);

    /** Takes an amount from the customer's card. */
    GatewayResult charge(String customer, BigDecimal amount, String description);

    /** The answer of the gateway: approved with its reference, or declined. */
    record GatewayResult(boolean approved, String reference) {

        public static GatewayResult approvedWith(String reference) {
            return new GatewayResult(true, reference);
        }

        public static GatewayResult declined() {
            return new GatewayResult(false, null);
        }
    }
}
