package tqs.ua.pedalpoint.backend.trip;

public class TripNotFoundException extends RuntimeException {

    public TripNotFoundException(Long id) {
        super("Trip " + id + " not found");
    }
}
