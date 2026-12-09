package tqs.ua.pedalpoint.backend.payment;

public enum ChargeType {
    /** Held when the e-bike is unlocked (US-39, R15). */
    DEPOSIT,
    /** The minutes over the included time, charged when the trip ends (US-12, R12). */
    OVERTIME
}
