package tqs.ua.pedalpoint.backend.fleet;

public class FleetBikeNotFoundException extends RuntimeException {

    public FleetBikeNotFoundException(Long id) {
        super("E-bike " + id + " not found");
    }
}
