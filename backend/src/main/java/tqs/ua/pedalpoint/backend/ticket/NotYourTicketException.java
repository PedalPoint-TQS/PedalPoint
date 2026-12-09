package tqs.ua.pedalpoint.backend.ticket;

/** A technician tried to close a ticket assigned to someone else (HTTP 403). */
public class NotYourTicketException extends RuntimeException {

    public NotYourTicketException(String message) {
        super(message);
    }
}
