package tqs.ua.pedalpoint.backend.trip;

public class BikeNotFoundException extends RuntimeException {

    public BikeNotFoundException(String code) {
        super("E-bike " + code + " not found");
    }
}
