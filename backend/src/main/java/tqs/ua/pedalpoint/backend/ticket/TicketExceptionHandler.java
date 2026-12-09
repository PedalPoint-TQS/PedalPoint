package tqs.ua.pedalpoint.backend.ticket;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Ticket errors become RFC 9457 problem responses; `detail` is the message shown to the operator or technician.
 * Invalid request data gets the standard 400 problem response.
 */
@RestControllerAdvice(assignableTypes = TicketController.class)
class TicketExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(TicketRejectedException.class)
    ProblemDetail rejected(TicketRejectedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(TicketNotFoundException.class)
    ProblemDetail notFound(TicketNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(NotYourTicketException.class)
    ProblemDetail notYours(NotYourTicketException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
    }
}
