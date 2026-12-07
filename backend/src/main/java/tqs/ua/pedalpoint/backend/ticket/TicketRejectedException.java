package tqs.ua.pedalpoint.backend.ticket;

/** A ticket rule was not met (HTTP 409). The message is shown to the operator or the technician. */
public class TicketRejectedException extends RuntimeException {

    public TicketRejectedException(String message) {
        super(message);
    }
}
