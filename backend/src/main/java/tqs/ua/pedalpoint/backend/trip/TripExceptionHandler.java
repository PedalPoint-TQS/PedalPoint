package tqs.ua.pedalpoint.backend.trip;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Trip errors become RFC 9457 problem responses; `detail` is the message shown to the user. */
@RestControllerAdvice(assignableTypes = TripController.class)
class TripExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(HubFullException.class)
    ProblemDetail hubFull(HubFullException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setProperty("suggestedHub", e.getSuggestedHub());
        return problem;
    }

    @ExceptionHandler(TripRejectedException.class)
    ProblemDetail rejected(TripRejectedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler({ BikeNotFoundException.class, TripNotFoundException.class })
    ProblemDetail notFound(RuntimeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(NotYourTripException.class)
    ProblemDetail notYours(NotYourTripException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
    }
}
