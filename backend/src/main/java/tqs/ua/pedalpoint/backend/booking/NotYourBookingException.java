package tqs.ua.pedalpoint.backend.booking;

public class NotYourBookingException extends RuntimeException {

    public NotYourBookingException() {
        super("This booking belongs to another user");
    }
}
