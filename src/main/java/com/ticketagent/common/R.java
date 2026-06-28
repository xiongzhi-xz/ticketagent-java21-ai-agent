package com.ticketagent.common;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record R<T>(int code, String message, T data) {

    public static <T> R<T> ok(T data) {
        return new R<>(0, "success", data);
    }

    public static R<Void> ok() {
        return new R<>(0, "success", null);
    }

    public static R<Void> fail(ErrorCode errorCode) {
        return new R<>(errorCode.getCode(), errorCode.getMessage(), null);
    }

    public static R<Void> fail(ErrorCode errorCode, String detail) {
        return new R<>(errorCode.getCode(), detail, null);
    }

    public static R<Void> fail(int code, String message) {
        return new R<>(code, message, null);
    }
}
