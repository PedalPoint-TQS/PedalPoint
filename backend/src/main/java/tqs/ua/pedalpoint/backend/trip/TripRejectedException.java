package tqs.ua.pedalpoint.backend.trip;

/** A trip rule was not met (HTTP 409). The message is shown to the user. */
public class TripRejectedException extends RuntimeException {

    public TripRejectedException(String message) {
        super(message);
    }
}
