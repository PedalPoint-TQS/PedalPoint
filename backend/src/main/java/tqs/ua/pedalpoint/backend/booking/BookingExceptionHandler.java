package tqs.ua.pedalpoint.backend.booking;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import tqs.ua.pedalpoint.backend.bike.HubNotFoundException;

/** Booking errors become RFC 9457 problem responses; `detail` is the message shown to the user. */
@RestControllerAdvice(assignableTypes = BookingController.class)
class BookingExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(InvalidBookingPeriodException.class)
    ProblemDetail invalidPeriod(InvalidBookingPeriodException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(BookingRejectedException.class)
    ProblemDetail rejected(BookingRejectedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler({ BookingNotFoundException.class, HubNotFoundException.class })
    ProblemDetail notFound(RuntimeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(NotYourBookingException.class)
    ProblemDetail notYours(NotYourBookingException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
    }
}
