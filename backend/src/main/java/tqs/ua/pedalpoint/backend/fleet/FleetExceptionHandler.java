package tqs.ua.pedalpoint.backend.fleet;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import tqs.ua.pedalpoint.backend.bike.HubNotFoundException;

/**
 * Fleet errors become RFC 9457 problem responses; `detail` is the message shown to the operator.
 * Invalid request data (blank code, unknown type, battery out of range) gets the standard 400 problem response;
 * an invalid hub (location, capacity) is a 400 with its own message.
 */
@RestControllerAdvice(assignableTypes = FleetController.class)
class FleetExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(FleetRejectedException.class)
    ProblemDetail rejected(FleetRejectedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(InvalidHubException.class)
    ProblemDetail invalidHub(InvalidHubException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler({ FleetBikeNotFoundException.class, HubNotFoundException.class })
    ProblemDetail notFound(RuntimeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }
}
