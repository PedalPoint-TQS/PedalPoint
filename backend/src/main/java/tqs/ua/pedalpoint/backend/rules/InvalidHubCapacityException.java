package tqs.ua.pedalpoint.backend.rules;

/** The new capacity is missing or not greater than zero (HTTP 400). */
public class InvalidHubCapacityException extends RuntimeException {

    public InvalidHubCapacityException(String message) {
        super(message);
    }
}
