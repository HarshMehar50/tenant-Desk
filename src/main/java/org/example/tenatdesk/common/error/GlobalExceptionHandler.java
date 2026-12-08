package org.example.tenatdesk.common.error;

import jakarta.validation.ConstraintViolationException;
import org.example.tenatdesk.common.web.RequestIdFilter;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.net.URI;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * Turns every exception into an RFC 9457 problem response:
 * <pre>
 * {
 *   "type": "about:blank", "title": "Not Found", "status": 404,
 *   "detail": "Ticket '42' was not found", "instance": "/api/tickets/42",
 *   "code": "RESOURCE_NOT_FOUND", "requestId": "...", "timestamp": "...",
 *   "errors": [ { "field": "subject", "message": "must not be blank" } ]   // validation only
 * }
 * </pre>
 * Spring MVC's own exceptions (404 route, 405, 415, ...) are handled by the parent class and enriched
 * in {@link #createResponseEntity}.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    static final String CODE = "code";
    static final String REQUEST_ID = "requestId";
    static final String TIMESTAMP = "timestamp";
    static final String ERRORS = "errors";

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Object> handleApiException(ApiException ex, WebRequest request) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(ex.getCode().status(), ex.getMessage());
        body.setProperty(CODE, ex.getCode().name());
        return createResponseEntity(body, HttpHeaders.EMPTY, ex.getCode().status(), request);
    }

    /** Bean validation on service-layer method arguments ({@code @Validated} classes). */
    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<Object> handleConstraintViolation(ConstraintViolationException ex, WebRequest request) {
        List<FieldError> errors = ex.getConstraintViolations().stream()
                .map(v -> new FieldError(v.getPropertyPath().toString(), v.getMessage()))
                .sorted(Comparator.comparing(FieldError::field))
                .toList();
        return validationResponse(errors, request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Object> handleDataIntegrity(DataIntegrityViolationException ex, WebRequest request) {
        // The cause contains SQL and constraint names: log it, don't return it.
        log.warn("Data integrity violation: {}", ex.getMostSpecificCause().getMessage());
        return problem(ErrorCode.CONFLICT, "The request conflicts with existing data", request);
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ResponseEntity<Object> handleOptimisticLock(ObjectOptimisticLockingFailureException ex, WebRequest request) {
        return problem(ErrorCode.CONFLICT, "The resource was modified by someone else; reload and retry", request);
    }

    /** Unknown property in a {@code ?sort=} parameter. */
    @ExceptionHandler(PropertyReferenceException.class)
    ResponseEntity<Object> handleBadSort(PropertyReferenceException ex, WebRequest request) {
        return problem(ErrorCode.BAD_REQUEST, "Cannot sort by '%s'".formatted(ex.getPropertyName()), request);
    }

    /** {@code @PreAuthorize} failures thrown from controllers (URL rules are handled in SecurityConfig). */
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Object> handleAccessDenied(AccessDeniedException ex, WebRequest request) {
        return problem(ErrorCode.FORBIDDEN, "Access denied", request);
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<Object> handleAuthentication(AuthenticationException ex, WebRequest request) {
        return problem(ErrorCode.UNAUTHORIZED, "Authentication required", request);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
        log.error("Unhandled exception", ex);
        return problem(ErrorCode.INTERNAL_ERROR, "An unexpected error occurred", request);
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldError> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> new FieldError(e.getField(), e.getDefaultMessage()))
                .sorted(Comparator.comparing(FieldError::field))
                .toList();
        return validationResponse(errors, request);
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldError> errors = ex.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> new FieldError(
                                result.getMethodParameter().getParameterName(), error.getDefaultMessage())))
                .toList();
        return validationResponse(errors, request);
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return problem(ErrorCode.MALFORMED_REQUEST, "Request body is missing or is not valid JSON", request);
    }

    /** Every response from this handler passes through here: add code, requestId and timestamp. */
    @Override
    protected ResponseEntity<Object> createResponseEntity(
            @Nullable Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        if (body instanceof ProblemDetail problem) {
            if (problem.getProperties() == null || !problem.getProperties().containsKey(CODE)) {
                problem.setProperty(CODE, ErrorCode.fromStatus(statusCode).name());
            }
            if (problem.getInstance() == null && request instanceof ServletWebRequest servletRequest) {
                problem.setInstance(URI.create(servletRequest.getRequest().getRequestURI()));
            }
            problem.setProperty(REQUEST_ID, MDC.get(RequestIdFilter.MDC_KEY));
            problem.setProperty(TIMESTAMP, Instant.now().toString());
        }
        return super.createResponseEntity(body, headers, statusCode, request);
    }

    private ResponseEntity<Object> validationResponse(List<FieldError> errors, WebRequest request) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Request validation failed");
        body.setProperty(CODE, ErrorCode.VALIDATION_FAILED.name());
        body.setProperty(ERRORS, errors);
        return createResponseEntity(body, HttpHeaders.EMPTY, HttpStatus.BAD_REQUEST, request);
    }

    private ResponseEntity<Object> problem(ErrorCode code, String detail, WebRequest request) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(code.status(), detail);
        body.setProperty(CODE, code.name());
        return createResponseEntity(body, HttpHeaders.EMPTY, code.status(), request);
    }
}
