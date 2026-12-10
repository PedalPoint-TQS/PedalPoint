package tqs.ua.pedalpoint.backend.payment;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The payment gateway of I4: no money moves. Every hold and charge is approved, except the next one after
 * {@link #declineNextPayment()}, which the tests use to simulate a refused card. Releases are always approved.
 */
@Component
public class SimulatedPaymentAdapter implements PaymentGateway {

    private static final Logger LOG = LoggerFactory.getLogger(SimulatedPaymentAdapter.class);

    private final AtomicBoolean declineNext = new AtomicBoolean(false);

    /** The next hold or charge is declined, as when the card is refused. */
    public void declineNextPayment() {
        declineNext.set(true);
    }

    /** Back to approving every payment. */
    public void reset() {
        declineNext.set(false);
    }

    @Override
    public GatewayResult hold(String customer, BigDecimal amount, String description) {
        return answer("hold", amount, description);
    }

    @Override
    public GatewayResult release(String reference) {
        LOG.info("Simulated release of {}", reference);
        return GatewayResult.approvedWith(reference);
    }

    @Override
    public GatewayResult charge(String customer, BigDecimal amount, String description) {
        return answer("charge", amount, description);
    }

    private GatewayResult answer(String operation, BigDecimal amount, String description) {
        if (declineNext.getAndSet(false)) {
            LOG.info("Simulated {} of {} EUR declined: {}", operation, amount, description);
            return GatewayResult.declined();
        }
        String reference = "sim_" + UUID.randomUUID();
        LOG.info("Simulated {} of {} EUR approved ({}): {}", operation, amount, reference, description);
        return GatewayResult.approvedWith(reference);
    }
}
