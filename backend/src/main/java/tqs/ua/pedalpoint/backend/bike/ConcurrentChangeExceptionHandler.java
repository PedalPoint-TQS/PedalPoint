package tqs.ua.pedalpoint.backend.bike;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * PDP-470: an e-bike changed by two requests at the same time (@Version on Bike) gives 409 to the one that lost, for
 * every endpoint; the request can be sent again. Last in order, so the handlers of each area come first.
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
class ConcurrentChangeExceptionHandler {

    static final String CHANGED_MEANWHILE = "The e-bike was changed at the same time. Please try again";

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ProblemDetail changedMeanwhile(OptimisticLockingFailureException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, CHANGED_MEANWHILE);
    }
}
