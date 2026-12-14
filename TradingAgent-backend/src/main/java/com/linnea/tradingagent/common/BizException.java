package com.linnea.tradingagent.common;

import org.springframework.http.HttpStatus;

public class BizException extends RuntimeException {

    private final int code;
    private final HttpStatus httpStatus;

    public BizException(int code, HttpStatus httpStatus, String message) {
        super(message);
        this.code = code;
        this.httpStatus = httpStatus;
    }

    public static BizException badRequest(String message) {
        return new BizException(40001, HttpStatus.BAD_REQUEST, message);
    }

    public static BizException unauthorized() {
        return new BizException(40101, HttpStatus.UNAUTHORIZED, "未登录或登录已失效");
    }

    public static BizException forbidden(String message) {
        return new BizException(40301, HttpStatus.FORBIDDEN, message);
    }

    public static BizException notFound(String message) {
        return new BizException(40401, HttpStatus.NOT_FOUND, message);
    }

    public static BizException conflict(int code, String message) {
        return new BizException(code, HttpStatus.CONFLICT, message);
    }

    public int getCode() {
        return code;
    }

    public HttpStatus getHttpStatus() {
        return httpStatus;
    }
}
