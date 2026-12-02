package tqs.ua.pedalpoint.backend.trip;

/** A user tried to act on a trip of another user (HTTP 403, NFR3). */
public class NotYourTripException extends RuntimeException {

    public NotYourTripException() {
        super("This trip belongs to another user");
    }
}
