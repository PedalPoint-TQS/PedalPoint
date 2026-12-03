package tqs.ua.pedalpoint.backend.booking;

public class BookingNotFoundException extends RuntimeException {

    public BookingNotFoundException(Long id) {
        super("Booking " + id + " not found");
    }
}
