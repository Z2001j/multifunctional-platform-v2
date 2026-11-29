package com.mfp.auth.config;

import cn.dev33.satoken.exception.NotLoginException;
import com.mfp.common.R;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Sa-Token 未登录异常 → 统一错误码 A0003
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
public class SaTokenExceptionHandler {

    @ExceptionHandler(NotLoginException.class)
    public R<Void> notLogin(NotLoginException e) {
        return R.fail(10003, "未登录或会话已过期");
    }
}
