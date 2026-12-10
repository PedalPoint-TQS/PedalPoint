package tqs.ua.pedalpoint.backend.payment;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves a refused deposit in its own transaction: the unlock is rolled back (the trip does not start), but the
 * refused payment stays recorded.
 */
@Component
class FailedChargeRecorder {

    private final ChargeRepository chargeRepository;

    FailedChargeRecorder(ChargeRepository chargeRepository) {
        this.chargeRepository = chargeRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(Charge charge) {
        chargeRepository.save(charge);
    }
}
