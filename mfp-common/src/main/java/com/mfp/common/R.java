package com.mfp.common;

import lombok.Data;

import java.io.Serializable;

/**
 * 统一响应体：{ code, message, data, traceId }
 */
@Data
public class R<T> implements Serializable {

    private int code;
    private String message;
    private T data;
    private String traceId;

    public static <T> R<T> ok() {
        return build(0, "success", null);
    }

    public static <T> R<T> ok(T data) {
        return build(0, "success", data);
    }

    public static <T> R<T> fail(ErrorCode ec) {
        return build(ec.getCode(), ec.getMessage(), null);
    }

    public static <T> R<T> fail(ErrorCode ec, String message) {
        return build(ec.getCode(), message, null);
    }

    public static <T> R<T> fail(int code, String message) {
        return build(code, message, null);
    }

    public static <T> R<T> build(int code, String message, T data) {
        R<T> r = new R<>();
        r.code = code;
        r.message = message;
        r.data = data;
        return r;
    }

    public boolean isSuccess() {
        return this.code == 0;
    }
}
