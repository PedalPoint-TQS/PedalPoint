package tqs.ua.pedalpoint.backend.rules;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Invalid rules and invalid request bodies become RFC 9457 problem responses (HTTP 400). */
@RestControllerAdvice(assignableTypes = UsageRulesController.class)
class UsageRulesExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(InvalidUsageRulesException.class)
    ProblemDetail invalidRules(InvalidUsageRulesException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }
}
