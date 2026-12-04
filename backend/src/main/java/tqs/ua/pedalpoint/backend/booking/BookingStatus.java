package tqs.ua.pedalpoint.backend.booking;

/**
 * CONFIRMED: waiting for the start (an e-bike is assigned 10 minutes before it).
 * PICKED_UP: the user unlocked the assigned e-bike. EXPIRED: not picked up in time. CANCELLED: by the user.
 */
public enum BookingStatus {
    CONFIRMED,
    PICKED_UP,
    EXPIRED,
    CANCELLED
}
