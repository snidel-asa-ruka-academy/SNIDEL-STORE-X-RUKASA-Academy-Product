package com.snidel.store.shared.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.net.URI;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final MediaType PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON;

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ProblemDetail> handleAppException(AppException ex, HttpServletRequest request) {
        return buildProblem(
                ex.getStatus(),
                titleFor(ex.getStatus()),
                ex.getMessage(),
                ex.getCode(),
                ex.getField(),
                request
        );
    }

    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<ProblemDetail> handleTooManyRequests(
            TooManyRequestsException ex,
            HttpServletRequest request
    ) {
        ResponseEntity<ProblemDetail> response = buildProblem(
                HttpStatus.TOO_MANY_REQUESTS,
                "Quá nhiều yêu cầu",
                ex.getMessage(),
                ex.getCode(),
                ex.getField(),
                request
        );
        return ResponseEntity.status(response.getStatusCode())
                .contentType(PROBLEM_JSON)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
                .body(response.getBody());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex,
            HttpServletRequest request
    ) {
        FieldError firstError = ex.getBindingResult().getFieldErrors().stream().findFirst().orElse(null);
        String field = firstError != null ? firstError.getField() : null;
        String detail = firstError != null ? firstError.getDefaultMessage() : "Dữ liệu đầu vào không hợp lệ.";
        return buildProblem(
                HttpStatus.BAD_REQUEST,
                "Dữ liệu không hợp lệ",
                detail,
                "VALIDATION_ERROR",
                field,
                request
        );
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraintViolation(
            ConstraintViolationException ex,
            HttpServletRequest request
    ) {
        var first = ex.getConstraintViolations().stream().findFirst().orElse(null);
        String field = first != null ? first.getPropertyPath().toString() : null;
        String detail = first != null ? first.getMessage() : "Dữ liệu đầu vào không hợp lệ.";
        return buildProblem(
                HttpStatus.BAD_REQUEST,
                "Dữ liệu không hợp lệ",
                detail,
                "VALIDATION_ERROR",
                field,
                request
        );
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ProblemDetail> handleHandlerMethodValidation(
            HandlerMethodValidationException ex,
            HttpServletRequest request
    ) {
        String detail = ex.getAllErrors().stream()
                .map(err -> err.getDefaultMessage())
                .filter(msg -> msg != null && !msg.isBlank())
                .findFirst()
                .orElse("Tham số yêu cầu không hợp lệ.");
        return buildProblem(
                HttpStatus.BAD_REQUEST,
                "Dữ liệu không hợp lệ",
                detail,
                "VALIDATION_ERROR",
                null,
                request
        );
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ProblemDetail> handleMalformedInput(Exception ex, HttpServletRequest request) {
        return buildProblem(
                HttpStatus.BAD_REQUEST,
                "Dữ liệu không đúng định dạng",
                "Dữ liệu JSON gửi lên không đúng định dạng hoặc sai kiểu giá trị.",
                "INVALID_PAYLOAD",
                null,
                request
        );
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return buildProblem(
                HttpStatus.FORBIDDEN,
                "Không đủ quyền",
                "Bạn không có quyền thực hiện thao tác này.",
                "FORBIDDEN",
                null,
                request
        );
    }

    @ExceptionHandler({
            ErrorResponseException.class,
            NoHandlerFoundException.class,
            NoResourceFoundException.class,
            HttpRequestMethodNotSupportedException.class,
            HttpMediaTypeNotSupportedException.class,
            MissingServletRequestParameterException.class
    })
    public ResponseEntity<ProblemDetail> handleFrameworkError(Exception ex, HttpServletRequest request) {
        if (!(ex instanceof ErrorResponse errorResponse)) {
            return handleUnexpected(ex, request);
        }
        HttpStatusCode statusCode = errorResponse.getStatusCode();
        HttpStatus status = HttpStatus.resolve(statusCode.value());
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        String detail = switch (status) {
            case NOT_FOUND -> "Không tìm thấy tài nguyên yêu cầu.";
            case METHOD_NOT_ALLOWED -> "Phương thức HTTP không được hỗ trợ cho đường dẫn này.";
            case UNSUPPORTED_MEDIA_TYPE -> "Định dạng nội dung (Content-Type) không được hỗ trợ.";
            case BAD_REQUEST -> "Tham số yêu cầu không hợp lệ hoặc còn thiếu.";
            default -> status.getReasonPhrase();
        };
        return buildProblem(status, titleFor(status), detail, status.name(), null, request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleDataIntegrityViolation(
            DataIntegrityViolationException ex,
            HttpServletRequest request
    ) {
        log.warn("Data integrity violation on {} {}: {}", request.getMethod(), request.getRequestURI(),
                ex.getMostSpecificCause().getMessage());
        return buildProblem(
                HttpStatus.CONFLICT,
                titleFor(HttpStatus.CONFLICT),
                "Dữ liệu bị trùng hoặc vi phạm ràng buộc. Vui lòng thử lại.",
                "DATA_INTEGRITY_CONFLICT",
                null,
                request
        );
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled server error on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return buildProblem(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Lỗi hệ thống",
                "Hệ thống đang gặp sự cố. Vui lòng thử lại sau.",
                "INTERNAL_ERROR",
                null,
                request
        );
    }

    private static ResponseEntity<ProblemDetail> buildProblem(
            HttpStatus status,
            String title,
            String detail,
            String code,
            String field,
            HttpServletRequest request
    ) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create("about:blank"));
        problem.setTitle(title);
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", code);
        problem.setProperty("field", field);
        return ResponseEntity.status(status).contentType(PROBLEM_JSON).body(problem);
    }

    private static String titleFor(HttpStatus status) {
        return switch (status) {
            case BAD_REQUEST -> "Dữ liệu không hợp lệ";
            case UNAUTHORIZED -> "Chưa xác thực";
            case FORBIDDEN -> "Không đủ quyền";
            case NOT_FOUND -> "Không tìm thấy tài nguyên";
            case CONFLICT -> "Xung đột dữ liệu";
            case LOCKED -> "Tài khoản đang bị khóa";
            case METHOD_NOT_ALLOWED -> "Phương thức không được hỗ trợ";
            case UNSUPPORTED_MEDIA_TYPE -> "Định dạng không được hỗ trợ";
            default -> status.getReasonPhrase();
        };
    }
}
