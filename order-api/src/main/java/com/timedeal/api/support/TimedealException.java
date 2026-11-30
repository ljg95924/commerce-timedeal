package com.timedeal.api.support;

public class TimedealException extends RuntimeException {

    private final ErrorCode errorCode;

    public TimedealException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
