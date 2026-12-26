package dev.shubhrajit.orderservice;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns exceptions into RFC 9457 ProblemDetail JSON, so every error has one
 * shape:
 * {"type", "title", "status", "detail", "instance", ...extra properties}.
 *
 * <p>
 * Extending ResponseEntityExceptionHandler gives the same format for Spring
 * MVC's own errors
 * (malformed JSON, wrong content type, "abc" as an id, unknown path...) without
 * listing them here.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  /**
   * One entry of the 400 "errors" list. A record keeps the JSON order stable:
   * field, then message.
   */
  record FieldErrorDetail(String field, String message) {
  }

  @ExceptionHandler(OrderNotFoundException.class)
  public ProblemDetail handleNotFound(OrderNotFoundException ex) {
    return problem(HttpStatus.NOT_FOUND, "Order not found", ex.getMessage());
  }

  @ExceptionHandler(InvalidOrderStateException.class)
  public ProblemDetail handleInvalidState(InvalidOrderStateException ex) {
    return problem(HttpStatus.CONFLICT, "Invalid order state", ex.getMessage());
  }

  /**
   * @Valid failed: keep Spring's 400 body, and add which fields failed and why.
   */
  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    List<FieldErrorDetail> errors = ex.getBindingResult().getFieldErrors().stream()
        .map(e -> new FieldErrorDetail(e.getField(), e.getDefaultMessage()))
        .toList();
    ProblemDetail body = ex.getBody();
    body.setTitle("Validation failed");
    body.setDetail("Request body has " + errors.size() + " invalid field(s)");
    body.setProperty("errors", errors);
    return handleExceptionInternal(ex, body, headers, status, request);
  }

  /**
   * Anything unexpected: log the full stack trace for us, return a generic 500 to
   * the client.
   * Never echo ex.getMessage() here; it can leak SQL, class names or data.
   */
  @ExceptionHandler(Exception.class)
  public ProblemDetail handleUnexpected(Exception ex) {
    log.error("Unhandled exception", ex);
    return problem(
        HttpStatus.INTERNAL_SERVER_ERROR, "Internal error", "Something went wrong on our side");
  }

  private static ProblemDetail problem(HttpStatus status, String title, String detail) {
    ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
    pd.setTitle(title);
    return pd;
  }
}
