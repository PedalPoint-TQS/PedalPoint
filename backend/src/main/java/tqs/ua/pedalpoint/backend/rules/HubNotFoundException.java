package tqs.ua.pedalpoint.backend.rules;

/** No hub has the given id (HTTP 404). */
public class HubNotFoundException extends RuntimeException {

    public HubNotFoundException(Long id) {
        super("Hub " + id + " not found");
    }
}
