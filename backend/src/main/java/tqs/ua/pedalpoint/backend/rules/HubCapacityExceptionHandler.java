package tqs.ua.pedalpoint.backend.rules;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Errors of the hub capacity endpoint as RFC 9457 problem responses: 400, 404 and 409 with the reason. */
@RestControllerAdvice(assignableTypes = HubCapacityController.class)
class HubCapacityExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(InvalidHubCapacityException.class)
    ProblemDetail invalidCapacity(InvalidHubCapacityException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(HubNotFoundException.class)
    ProblemDetail hubNotFound(HubNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(HubCapacityConflictException.class)
    ProblemDetail belowParkedBikes(HubCapacityConflictException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }
}
