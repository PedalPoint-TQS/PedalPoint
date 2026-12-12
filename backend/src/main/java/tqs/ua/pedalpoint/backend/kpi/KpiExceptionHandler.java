package tqs.ua.pedalpoint.backend.kpi;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** An invalid period, and missing or malformed dates, become RFC 9457 problem responses (HTTP 400). */
@RestControllerAdvice(assignableTypes = KpiController.class)
class KpiExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(InvalidPeriodException.class)
    ProblemDetail invalidPeriod(InvalidPeriodException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }
}
