package tqs.ua.pedalpoint.backend.booking;

/** The requested period breaks the booking rules (HTTP 400). The message is shown to the user. */
public class InvalidBookingPeriodException extends RuntimeException {

    public InvalidBookingPeriodException(String message) {
        super(message);
    }
}
