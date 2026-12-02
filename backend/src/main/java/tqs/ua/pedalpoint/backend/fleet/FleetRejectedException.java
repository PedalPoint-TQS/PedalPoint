package tqs.ua.pedalpoint.backend.fleet;

/** A fleet rule was not met (HTTP 409). The message is shown to the operator. */
public class FleetRejectedException extends RuntimeException {

    public FleetRejectedException(String message) {
        super(message);
    }
}
