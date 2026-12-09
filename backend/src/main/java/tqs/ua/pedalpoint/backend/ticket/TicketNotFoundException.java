package tqs.ua.pedalpoint.backend.ticket;

/** An unknown ticket, e-bike or account (HTTP 404). */
public class TicketNotFoundException extends RuntimeException {

    public TicketNotFoundException(String message) {
        super(message);
    }
}
