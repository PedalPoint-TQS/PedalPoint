package tqs.ua.pedalpoint.backend.payment;

public enum ChargeStatus {
    /** A deposit held on the card while the trip is active. */
    HELD,
    /** A deposit given back when the trip ended. */
    RELEASED,
    /** An amount taken from the card. */
    CHARGED,
    /** The gateway refused the payment. */
    FAILED
}
