package com.jeevantech.payroll.exception;

import com.jeevantech.payroll.util.ClientIp;
import com.jeevantech.payroll.dto.response.ErrorResponse;
import com.jeevantech.payroll.service.report.GotenbergReportRenderer.ReportRenderException;
import com.jeevantech.payroll.util.LoggingUtils;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import jakarta.validation.ConstraintViolationException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

        @ExceptionHandler(EmployeeNotFoundException.class)
        public ResponseEntity<ErrorResponse> handleEmployeeNotFoundException(
                        EmployeeNotFoundException ex,
                        HttpServletRequest request) {
                log.warn("Employee not found: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.NOT_FOUND, error);
        }

        @ExceptionHandler(ResourceNotFoundException.class)
        public ResponseEntity<ErrorResponse> handleResourceNotFoundException(
                        ResourceNotFoundException ex,
                        HttpServletRequest request) {
                log.warn("Resource not found: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.NOT_FOUND, error);
        }

        @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
        public ResponseEntity<ErrorResponse> handleNoResourceFoundException(
                        org.springframework.web.servlet.resource.NoResourceFoundException ex,
                        HttpServletRequest request) {
                log.warn("Resource not found at {}: {}", request.getRequestURI(), ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message("The requested resource was not found.")
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.NOT_FOUND, error);
        }

        @ExceptionHandler(PayrollRunStateException.class)
        public ResponseEntity<ErrorResponse> handlePayrollRunStateException(
                        PayrollRunStateException ex,
                        HttpServletRequest request) {
                log.warn("Payroll run state conflict: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.CONFLICT, error);
        }

        @ExceptionHandler(TaskCloseConfirmationRequiredException.class)
        public ResponseEntity<ErrorResponse> handleTaskCloseConfirmationRequired(
                        TaskCloseConfirmationRequiredException ex,
                        HttpServletRequest request) {
                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .code(TaskCloseConfirmationRequiredException.CODE)
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.CONFLICT, error);
        }

        @ExceptionHandler(DuplicateResourceException.class)
        public ResponseEntity<ErrorResponse> handleDuplicateResourceException(
                        DuplicateResourceException ex,
                        HttpServletRequest request) {
                log.warn("Duplicate resource: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.CONFLICT, error);
        }

        @ExceptionHandler(JobAlreadyRunningException.class)
        public ResponseEntity<ErrorResponse> handleJobAlreadyRunning(
                        JobAlreadyRunningException ex,
                        HttpServletRequest request) {
                log.warn("Job already running at {}: {}", request.getRequestURI(), ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.CONFLICT, error);
        }

        @ExceptionHandler(DataIntegrityViolationException.class)
        public ResponseEntity<ErrorResponse> handleDataIntegrityViolationException(
                        DataIntegrityViolationException ex,
                        HttpServletRequest request) {
                log.warn("Data integrity violation at {}: {}", request.getRequestURI(), ex.getMessage());

                // Distinguish unique-constraint failures from null/FK violations.
                // Never surface the raw SQL message — just the category.
                String userMessage;
                Throwable root = ex.getRootCause();
                String rootMsg = root != null ? root.getMessage() : ex.getMessage();
                if (rootMsg != null && (rootMsg.toLowerCase().contains("duplicate") ||
                        rootMsg.toLowerCase().contains("unique"))) {
                        userMessage = "Value already exists. Please use a unique value.";
                } else if (rootMsg != null && (rootMsg.toLowerCase().contains("null") ||
                        rootMsg.toLowerCase().contains("not null"))) {
                        userMessage = "A required field is missing. Please check your request.";
                } else if (rootMsg != null && (rootMsg.toLowerCase().contains("foreign key") ||
                        rootMsg.toLowerCase().contains("referenced"))) {
                        userMessage = "The request references a record that does not exist or cannot be modified.";
                } else {
                        userMessage = "The request contains invalid data. Please check your input.";
                }

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(userMessage)
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.CONFLICT, error);
        }

        @ExceptionHandler(OptimisticLockingFailureException.class)
        public ResponseEntity<ErrorResponse> handleOptimisticLockingFailureException(
                        OptimisticLockingFailureException ex,
                        HttpServletRequest request) {
                log.warn("Optimistic locking conflict: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message("This record was modified or approved by another user. Please refresh and try again.")
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.CONFLICT, error);
        }

        @ExceptionHandler({ InvalidCredentialsException.class, BadCredentialsException.class })
        public ResponseEntity<ErrorResponse> handleInvalidCredentialsException(
                        Exception ex,
                        HttpServletRequest request) {
                log.warn("Invalid credentials: {}", ex.getMessage());

                String message = ex.getMessage();
                if (message == null || message.equals("Bad credentials")) {
                        message = "Invalid username or password";
                }

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(message)
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.UNAUTHORIZED, error);
        }

        @ExceptionHandler({ UsernameNotFoundException.class, AuthenticationServiceException.class })
        public ResponseEntity<ErrorResponse> handleUsernameNotFoundException(
                        Exception ex,
                        HttpServletRequest request) {
                log.warn("Authentication failed: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message("Invalid username or password")
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.UNAUTHORIZED, error);
        }

        @ExceptionHandler(AuthenticationException.class)
        public ResponseEntity<ErrorResponse> handleAuthenticationException(
                        AuthenticationException ex,
                        HttpServletRequest request) {
                log.warn("Authentication failed: {}", ex.getMessage(), ex);

                // The exception's own text is NOT echoed back. Spring Security raises
                // AuthenticationException for infrastructure failures too — a dead datasource
                // surfaces here as AuthenticationServiceException wrapping a JDBC message — so
                // echoing it puts database and configuration detail on the login screen, in front
                // of an unauthenticated caller. The log above keeps the real cause.
                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message("Authentication failed. Please check your credentials and try again.")
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.UNAUTHORIZED, error);
        }

        @ExceptionHandler({ InsufficientPermissionsException.class, AccessDeniedException.class })
        public ResponseEntity<ErrorResponse> handleAccessDeniedException(
                        Exception ex,
                        HttpServletRequest request) {
                log.warn("Access denied: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message("You do not have permission to access this resource")
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.FORBIDDEN, error);
        }

        @ExceptionHandler(InvalidPasswordException.class)
        public ResponseEntity<ErrorResponse> handleInvalidPasswordException(
                        InvalidPasswordException ex,
                        HttpServletRequest request) {
                log.warn("Invalid password: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.BAD_REQUEST, error);
        }

        @ExceptionHandler(FileUploadException.class)
        public ResponseEntity<ErrorResponse> handleFileUploadException(
                        FileUploadException ex,
                        HttpServletRequest request) {
                log.error("File upload error: {}", ex.getMessage(), ex);

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.BAD_REQUEST, error);
        }

        @ExceptionHandler(MethodArgumentNotValidException.class)
        public ResponseEntity<ErrorResponse> handleValidationException(
                        MethodArgumentNotValidException ex,
                        HttpServletRequest request) {
                log.warn("Validation error: {}", ex.getMessage());

                List<ErrorResponse.FieldError> fieldErrors = new ArrayList<>();
                List<String> messages = new ArrayList<>();
                ex.getBindingResult().getAllErrors().forEach(error -> {
                        String fieldName = error instanceof FieldError ? ((FieldError) error).getField() : error.getObjectName();
                        String errorMessage = error.getDefaultMessage();
                        fieldErrors.add(ErrorResponse.FieldError.builder()
                                        .field(fieldName)
                                        .message(errorMessage)
                                        .build());
                        // Custom messages are full sentences ("Employee number must be 4 to 10 digits");
                        // only stock messages ("must not be null") need the field name for context.
                        boolean isSentence = errorMessage != null && !errorMessage.isEmpty()
                                        && Character.isUpperCase(errorMessage.charAt(0));
                        messages.add(isSentence ? errorMessage : fieldName + " " + errorMessage);
                });

                String joinedMessage = messages.isEmpty() ? "Validation failed" : "Validation failed: " + String.join(", ", messages);
                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(joinedMessage)
                                .errors(fieldErrors)
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.BAD_REQUEST, error);
        }

        @ExceptionHandler(ValidationException.class)
        public ResponseEntity<ErrorResponse> handleValidationException(
                        ValidationException ex,
                        HttpServletRequest request) {
                log.warn("Validation error: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.BAD_REQUEST, error);
        }

        @ExceptionHandler(RateLimitExceededException.class)
        public ResponseEntity<ErrorResponse> handleRateLimitExceededException(
                        RateLimitExceededException ex,
                        HttpServletRequest request) {
                log.warn("Rate limit exceeded: {} - IP: {}", ex.getMessage(), ClientIp.of(request));

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                                .header("Retry-After", String.valueOf(ex.getRetryAfterSeconds()))
                                .contentType(MediaType.APPLICATION_JSON)
                                .body(error);
        }

        @ExceptionHandler(IllegalArgumentException.class)
        public ResponseEntity<ErrorResponse> handleIllegalArgumentException(
                        IllegalArgumentException ex,
                        HttpServletRequest request) {
                // Log the message and stack trace for support — never echo it: may contain font/bundle paths,
                // service URLs or config property names (A21).
                log.warn("Illegal argument at {}: {}", request.getRequestURI(), ex.getMessage(), ex);

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message("The request contains an invalid value. Please check your input.")
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.BAD_REQUEST, error);
        }

        @ExceptionHandler(IllegalStateException.class)
        public ResponseEntity<ErrorResponse> handleIllegalStateException(
                        IllegalStateException ex,
                        HttpServletRequest request) {
                // Log the message and stack trace for support — never echo it: may contain font/bundle paths,
                // service URLs or config property names (A21).
                log.warn("Illegal state at {}: {}", request.getRequestURI(), ex.getMessage(), ex);

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message("The operation could not be completed due to the current state of the data. Please refresh and try again.")
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return jsonError(HttpStatus.BAD_REQUEST, error);
        }

        @ExceptionHandler({
                HttpMessageNotReadableException.class,
                DateTimeParseException.class
        })
        public ResponseEntity<ErrorResponse> handleBadRequestExceptions(Exception ex, HttpServletRequest request) {
                log.warn("Bad request exception at {}: {}", request.getRequestURI(), ex.getMessage());

                String message = "The request could not be processed due to invalid parameters or malformed data.";
                // Do not leak internal exception details to the client

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(message)
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();
                return jsonError(HttpStatus.BAD_REQUEST, error);
        }

        /**
         * An unknown {@code sortBy}/{@code sort} property reached Spring Data (for example
         * {@code ?sortBy=nonsense}). It is a client error, not a server failure. Depending on the
         * query style Spring surfaces it either directly or wrapped in
         * {@link InvalidDataAccessApiUsageException}; any other data-access usage error still goes
         * to the generic handler.
         */
        @ExceptionHandler({ PropertyReferenceException.class, InvalidDataAccessApiUsageException.class })
        public ResponseEntity<ErrorResponse> handleInvalidSortProperty(Exception ex, HttpServletRequest request) {
                boolean sortProblem = false;
                for (Throwable t = ex; t != null; t = (t.getCause() == t ? null : t.getCause())) {
                        String name = t.getClass().getSimpleName();
                        String msg = t.getMessage() == null ? "" : t.getMessage();
                        if (t instanceof PropertyReferenceException || "UnknownPathException".equals(name)
                                        || msg.contains("No property '") || msg.contains("Could not resolve attribute")) {
                                sortProblem = true;
                                break;
                        }
                }
                if (!sortProblem) {
                        return handleGenericException(ex, request);
                }
                log.warn("Invalid sort/property reference at {}: {}", request.getRequestURI(), ex.getMessage());
                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message("Invalid sort field. Please choose a supported column to sort by.")
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();
                return jsonError(HttpStatus.BAD_REQUEST, error);
        }

        @ExceptionHandler(MethodArgumentTypeMismatchException.class)
        public ResponseEntity<ErrorResponse> handleMethodArgumentTypeMismatch(
                        MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
                log.warn("Type mismatch for parameter '{}' at {}: {}", ex.getName(), request.getRequestURI(), ex.getMessage());
                // Only expose the parameter name, never the value (could be PII)
                String message = "Invalid value for parameter '" + ex.getName() + "'. Please check the request.";
                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(message)
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();
                return jsonError(HttpStatus.BAD_REQUEST, error);
        }

        @ExceptionHandler(MissingServletRequestParameterException.class)
        public ResponseEntity<ErrorResponse> handleMissingServletRequestParameter(
                        MissingServletRequestParameterException ex, HttpServletRequest request) {
                log.warn("Missing required parameter '{}' at {}", ex.getParameterName(), request.getRequestURI());
                String message = "Required parameter '" + ex.getParameterName() + "' is missing.";
                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(message)
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();
                return jsonError(HttpStatus.BAD_REQUEST, error);
        }

        @ExceptionHandler(ConstraintViolationException.class)
        public ResponseEntity<ErrorResponse> handleConstraintViolationException(
                        ConstraintViolationException ex, HttpServletRequest request) {
                log.warn("Constraint violation at {}: {}", request.getRequestURI(), ex.getMessage());

                List<ErrorResponse.FieldError> fieldErrors = new ArrayList<>();
                List<String> messages = new ArrayList<>();
                ex.getConstraintViolations().forEach(cv -> {
                        // Property path like "methodName.paramName" — take the last segment
                        String path = cv.getPropertyPath().toString();
                        String fieldName = path.contains(".") ? path.substring(path.lastIndexOf('.') + 1) : path;
                        fieldErrors.add(ErrorResponse.FieldError.builder()
                                        .field(fieldName)
                                        .message(cv.getMessage())
                                        .build());
                        messages.add(fieldName + " " + cv.getMessage());
                });

                String joinedMessage = messages.isEmpty() ? "Validation failed" : "Validation failed: " + String.join(", ", messages);
                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(joinedMessage)
                                .errors(fieldErrors)
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();
                return jsonError(HttpStatus.BAD_REQUEST, error);
        }

        @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
        public ResponseEntity<ErrorResponse> handleMethodNotSupportedException(HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
                log.warn("Method not supported at {}: {}", request.getRequestURI(), ex.getMessage());
                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();
                return jsonError(HttpStatus.METHOD_NOT_ALLOWED, error);
        }

        @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
        public ResponseEntity<ErrorResponse> handleMediaTypeNotSupportedException(HttpMediaTypeNotSupportedException ex, HttpServletRequest request) {
                log.warn("Media type not supported at {}: {}", request.getRequestURI(), ex.getMessage());
                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();
                return jsonError(HttpStatus.UNSUPPORTED_MEDIA_TYPE, error);
        }

        @ExceptionHandler(MaxUploadSizeExceededException.class)
        public ResponseEntity<ErrorResponse> handleMaxUploadSizeExceededException(MaxUploadSizeExceededException ex, HttpServletRequest request) {
                log.warn("Max upload size exceeded at {}: {}", request.getRequestURI(), ex.getMessage());
                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message("File size exceeds the configured maximum limit.")
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();
                return jsonError(HttpStatus.PAYLOAD_TOO_LARGE, error);
        }

        /**
         * The catch-all. Reaching it means nothing above recognised the failure, so by definition
         * the exception's own text was never written for a user to read.
         *
         * <p>It is therefore NOT sent to the client. An unrecognised exception's message is
         * whatever some library chose to say, and that routinely includes the things an error
         * message must not carry: absolute URLs of internal services, configuration property and
         * environment-variable names, SQL and constraint names, class and file paths. What the
         * reader gets instead is a fixed sentence and the correlation id, which is the same id in
         * the log line below — enough for support to find the exact failure without publishing it.
         * </p>
         */
        @ExceptionHandler(Exception.class)
        public ResponseEntity<ErrorResponse> handleGenericException(Exception ex, HttpServletRequest request) {
                log.error("Unhandled exception at {}: {}", request.getRequestURI(), ex.getMessage(), ex);

                String reference = LoggingUtils.getCorrelationId();
                String message = "Something went wrong on the server and the request could not be "
                                + "completed. Please try again."
                                + (reference != null && !reference.isEmpty()
                                                ? " If it keeps happening, quote reference " + reference + "."
                                                : "");

                ErrorResponse error = ErrorResponse.builder()
                        .status("error")
                        .message(message)
                        .timestamp(LocalDateTime.now())
                        .path(request.getRequestURI())
                        .build();
                return jsonError(HttpStatus.INTERNAL_SERVER_ERROR, error);
        }

        /**
         * A report could not be rendered.
         *
         * <p>Handled separately from the catch-all so the reader is told the useful part — that
         * this is the PDF service and not their data, and that retrying is reasonable — while the
         * renderer's own message, which names the Gotenberg URL and the property that configures
         * it, stays in the log. {@code 503} rather than {@code 500}: the report itself is fine and
         * the same request usually succeeds once the sidecar is back.</p>
         */
        @ExceptionHandler(ReportRenderException.class)
        public ResponseEntity<ErrorResponse> handleReportRenderException(
                        ReportRenderException ex,
                        HttpServletRequest request) {
                log.error("Report rendering failed at {}: {}", request.getRequestURI(), ex.getMessage(), ex);

                String reference = LoggingUtils.getCorrelationId();
                String message = "The report could not be generated because the PDF service is "
                                + "temporarily unavailable. Please try again in a few minutes."
                                + (reference != null && !reference.isEmpty()
                                                ? " If it keeps happening, quote reference " + reference + "."
                                                : "");

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(message)
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();
                return jsonError(HttpStatus.SERVICE_UNAVAILABLE, error);
        }

        /**
         * Returns an error body that will actually be written, whatever the caller asked to accept.
         *
         * <p>Without the explicit content type this advice is silently defeated on the report
         * endpoints. They are mapped {@code produces = application/pdf} (or {@code text/csv}) and
         * their callers send a matching {@code Accept} header, so when Spring tries to serialise
         * this JSON {@link ErrorResponse} it finds no converter for the requested type, throws
         * {@code HttpMediaTypeNotAcceptableException} while handling the original exception, and
         * the client receives a bare {@code 500} with {@code content-length: 0}.</p>
         *
         * <p>That is the worst possible shape for a failure: the server logged a precise reason —
         * "Gotenberg is not reachable at ...", "no employees in range" — and the browser could only
         * report that the download failed. Naming the type explicitly makes Spring write the body
         * with the JSON converter and skip negotiation, so the reason reaches the user.</p>
         */
        private static ResponseEntity<ErrorResponse> jsonError(HttpStatus status, ErrorResponse error) {
                return ResponseEntity.status(status)
                                .contentType(MediaType.APPLICATION_JSON)
                                .body(error);
        }



}
