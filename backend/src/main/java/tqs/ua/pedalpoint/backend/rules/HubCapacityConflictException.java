package tqs.ua.pedalpoint.backend.rules;

/** The new capacity is below the number of e-bikes parked at the hub (HTTP 409). */
public class HubCapacityConflictException extends RuntimeException {

    public HubCapacityConflictException(String message) {
        super(message);
    }
}
