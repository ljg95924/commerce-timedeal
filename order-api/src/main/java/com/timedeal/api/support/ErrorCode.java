package com.timedeal.api.support;

import org.springframework.http.HttpStatus;

public enum ErrorCode {

    DEAL_NOT_FOUND(HttpStatus.NOT_FOUND, "타임딜을 찾을 수 없습니다."),
    NOT_STARTED(HttpStatus.BAD_REQUEST, "아직 판매가 시작되지 않았습니다."),
    SOLD_OUT(HttpStatus.CONFLICT, "품절되었습니다."),
    ALREADY_PURCHASED(HttpStatus.CONFLICT, "이미 구매한 타임딜입니다."),
    INVALID_USER(HttpStatus.BAD_REQUEST, "X-User-Id 헤더는 양의 정수여야 합니다."),
    LOCK_TIMEOUT(HttpStatus.SERVICE_UNAVAILABLE, "요청이 몰려 처리하지 못했습니다. 잠시 후 다시 시도해 주세요."),
    PUBLISH_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "주문을 접수하지 못했습니다. 잠시 후 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getMessage() {
        return message;
    }
}
