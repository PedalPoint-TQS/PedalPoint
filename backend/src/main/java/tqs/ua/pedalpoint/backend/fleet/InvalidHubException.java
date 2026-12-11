package tqs.ua.pedalpoint.backend.fleet;

/** The data of a new hub is not valid (HTTP 400). The message is shown to the operator. */
public class InvalidHubException extends RuntimeException {

    public InvalidHubException(String message) {
        super(message);
    }
}
