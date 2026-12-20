package dev.rollstack.web;

import dev.rollstack.round.RoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Errors of the JSON API as problem details: Spring MVC's own errors, such as invalid
 * input, and round errors with a stable {@code code} property. Limited to this package,
 * so the HTML screens and unknown addresses get the error page instead.
 */
@RestControllerAdvice(basePackageClasses = RoundErrors.class)
class RoundErrors extends ResponseEntityExceptionHandler {

    @ExceptionHandler(RoundException.class)
    ProblemDetail handle(RoundException e) {
        HttpStatus status = switch (e.kind()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CONFLICT -> HttpStatus.CONFLICT;
            case UNPROCESSABLE -> HttpStatus.UNPROCESSABLE_CONTENT;
        };
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.getMessage());
        problem.setProperty("code", e.code());
        return problem;
    }
}
