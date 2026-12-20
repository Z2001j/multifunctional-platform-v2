package com.mfp.common.web;

import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.exception.NotRoleException;
import com.mfp.common.ErrorCode;
import com.mfp.common.R;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 全局异常映射单测：Sa-Token 的权限异常要转成统一返回体的 10004，而不是落进兜底的 95000 / HTTP 500。
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void notPermission_mappedTo10004WithHttp200() {
        ResponseEntity<R<Void>> resp = handler.notPermission(new NotPermissionException("wf:def:create"));

        assertEquals(200, resp.getStatusCode().value());
        assertEquals(ErrorCode.A_NO_PERMISSION.getCode(), resp.getBody().getCode());
    }

    @Test
    void notRole_mappedTo10004WithHttp200() {
        ResponseEntity<R<Void>> resp = handler.notPermission(new NotRoleException("WF_ADMIN"));

        assertEquals(200, resp.getStatusCode().value());
        assertEquals(ErrorCode.A_NO_PERMISSION.getCode(), resp.getBody().getCode());
    }
}
