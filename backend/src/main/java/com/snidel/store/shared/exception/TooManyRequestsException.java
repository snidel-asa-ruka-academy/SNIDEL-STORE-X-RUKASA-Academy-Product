package com.snidel.store.shared.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class TooManyRequestsException extends AppException {

    private final long retryAfterSeconds;

    public TooManyRequestsException(long retryAfterSeconds) {
        this(retryAfterSeconds, "Quá nhiều lần đăng nhập thất bại. Vui lòng thử lại sau.");
    }

    public TooManyRequestsException(long retryAfterSeconds, String message) {
        super(
                HttpStatus.TOO_MANY_REQUESTS,
                "RATE_LIMITED",
                message
        );
        this.retryAfterSeconds = retryAfterSeconds;
    }
}
