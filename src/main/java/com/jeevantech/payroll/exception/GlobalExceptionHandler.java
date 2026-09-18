package com.jeevantech.payroll.exception;

import com.jeevantech.payroll.dto.response.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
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
import java.util.ArrayList;
import java.util.List;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

        @ExceptionHandler(EmployeeNotFoundException.class)
        public ResponseEntity<ErrorResponse> handleEmployeeNotFoundException(
                        EmployeeNotFoundException ex,
                        HttpServletRequest request) {
                log.error("Employee not found: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
        }

        @ExceptionHandler(ResourceNotFoundException.class)
        public ResponseEntity<ErrorResponse> handleResourceNotFoundException(
                        ResourceNotFoundException ex,
                        HttpServletRequest request) {
                log.error("Resource not found: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
        }

        @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
        public ResponseEntity<ErrorResponse> handleNoResourceFoundException(
                        org.springframework.web.servlet.resource.NoResourceFoundException ex,
                        HttpServletRequest request) {
                log.warn("Resource not found at {}: {}", request.getRequestURI(), ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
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

                return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
        }

        @ExceptionHandler(DuplicateResourceException.class)
        public ResponseEntity<ErrorResponse> handleDuplicateResourceException(
                        DuplicateResourceException ex,
                        HttpServletRequest request) {
                log.error("Duplicate resource: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
        }

        @ExceptionHandler(DataIntegrityViolationException.class)
        public ResponseEntity<ErrorResponse> handleDataIntegrityViolationException(
                        DataIntegrityViolationException ex,
                        HttpServletRequest request) {
                log.error("Data integrity violation at {}: {}", request.getRequestURI(), ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message("Value already exists")
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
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

                return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
        }

        @ExceptionHandler({ InvalidCredentialsException.class, BadCredentialsException.class })
        public ResponseEntity<ErrorResponse> handleInvalidCredentialsException(
                        Exception ex,
                        HttpServletRequest request) {
                log.error("Invalid credentials: {}", ex.getMessage());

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

                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error);
        }

        @ExceptionHandler({ UsernameNotFoundException.class, AuthenticationServiceException.class })
        public ResponseEntity<ErrorResponse> handleUsernameNotFoundException(
                        Exception ex,
                        HttpServletRequest request) {
                log.error("Authentication failed: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message("Invalid username or password")
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error);
        }

        @ExceptionHandler(ActiveSessionExistsException.class)
        public ResponseEntity<ErrorResponse> handleActiveSessionExistsException(
                        ActiveSessionExistsException ex,
                        HttpServletRequest request) {
                log.warn("Active session conflict: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
        }

        @ExceptionHandler(AuthenticationException.class)
        public ResponseEntity<ErrorResponse> handleAuthenticationException(
                        AuthenticationException ex,
                        HttpServletRequest request) {
                log.error("Authentication failed: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message("Authentication failed: " + ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error);
        }

        @ExceptionHandler({ InsufficientPermissionsException.class, AccessDeniedException.class })
        public ResponseEntity<ErrorResponse> handleAccessDeniedException(
                        Exception ex,
                        HttpServletRequest request) {
                log.error("Access denied: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message("You do not have permission to access this resource")
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(error);
        }

        @ExceptionHandler(InvalidPasswordException.class)
        public ResponseEntity<ErrorResponse> handleInvalidPasswordException(
                        InvalidPasswordException ex,
                        HttpServletRequest request) {
                log.error("Invalid password: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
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

                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
        }

        @ExceptionHandler(MethodArgumentNotValidException.class)
        public ResponseEntity<ErrorResponse> handleValidationException(
                        MethodArgumentNotValidException ex,
                        HttpServletRequest request) {
                log.error("Validation error: {}", ex.getMessage());

                List<ErrorResponse.FieldError> fieldErrors = new ArrayList<>();
                ex.getBindingResult().getAllErrors().forEach(error -> {
                        String fieldName = ((FieldError) error).getField();
                        String errorMessage = error.getDefaultMessage();
                        fieldErrors.add(ErrorResponse.FieldError.builder()
                                        .field(fieldName)
                                        .message(errorMessage)
                                        .build());
                });

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message("Validation failed")
                                .errors(fieldErrors)
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
        }

        @ExceptionHandler(ValidationException.class)
        public ResponseEntity<ErrorResponse> handleValidationException(
                        ValidationException ex,
                        HttpServletRequest request) {
                log.error("Validation error: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
        }

        @ExceptionHandler(RateLimitExceededException.class)
        public ResponseEntity<ErrorResponse> handleRateLimitExceededException(
                        RateLimitExceededException ex,
                        HttpServletRequest request) {
                log.warn("Rate limit exceeded: {} - IP: {}", ex.getMessage(), request.getRemoteAddr());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                                .header("Retry-After", String.valueOf(ex.getRetryAfterSeconds()))
                                .body(error);
        }

        @ExceptionHandler(IllegalArgumentException.class)
        public ResponseEntity<ErrorResponse> handleIllegalArgumentException(
                        IllegalArgumentException ex,
                        HttpServletRequest request) {
                log.error("Illegal argument: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
        }

        @ExceptionHandler(IllegalStateException.class)
        public ResponseEntity<ErrorResponse> handleIllegalStateException(
                        IllegalStateException ex,
                        HttpServletRequest request) {
                log.error("Illegal state: {}", ex.getMessage());

                ErrorResponse error = ErrorResponse.builder()
                                .status("error")
                                .message(ex.getMessage())
                                .timestamp(LocalDateTime.now())
                                .path(request.getRequestURI())
                                .build();

                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
        }

        @ExceptionHandler(Exception.class)
        public ResponseEntity<ErrorResponse> handleGenericException(Exception ex, HttpServletRequest request) {
                log.error("Unhandled exception at {}: {}", request.getRequestURI(), ex.getMessage(), ex);
                ErrorResponse error = ErrorResponse.builder()
                        .status("error")
                        .message("An internal server error occurred: " + ex.getMessage())
                        .timestamp(LocalDateTime.now())
                        .path(request.getRequestURI())
                        .build();
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
        }
}
