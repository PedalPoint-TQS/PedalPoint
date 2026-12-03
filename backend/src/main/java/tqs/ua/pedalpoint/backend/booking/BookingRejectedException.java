package tqs.ua.pedalpoint.backend.booking;

/** The booking cannot be made or changed now (HTTP 409). The message is shown to the user. */
public class BookingRejectedException extends RuntimeException {

    public BookingRejectedException(String message) {
        super(message);
    }
}
