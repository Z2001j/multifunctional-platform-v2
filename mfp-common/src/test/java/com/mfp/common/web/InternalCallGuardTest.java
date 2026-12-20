package com.mfp.common.web;

import com.mfp.common.BizException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 服务间调用凭证：/api/open/** 不走会话校验，只能凭内部令牌访问。
 */
class InternalCallGuardTest {

    @BeforeEach
    void reset() {
        InternalCallGuard.reset();
    }

    @AfterEach
    void clean() {
        InternalCallGuard.reset();
    }

    @Test
    void 未配置令牌_任意请求都放行() {
        InternalCallGuard.configure("  ");

        assertDoesNotThrow(() -> InternalCallGuard.check(null));
        assertDoesNotThrow(() -> InternalCallGuard.check("anything"));
    }

    @Test
    void 已配置令牌_令牌正确_放行() {
        InternalCallGuard.configure("s3cret-token");

        assertDoesNotThrow(() -> InternalCallGuard.check("s3cret-token"));
    }

    @Test
    void 已配置令牌_未带令牌_拒绝10004() {
        InternalCallGuard.configure("s3cret-token");

        BizException ex = assertThrows(BizException.class, () -> InternalCallGuard.check(null));
        assertEquals(10004, ex.getCode());
    }

    @Test
    void 已配置令牌_令牌错误_拒绝10004() {
        InternalCallGuard.configure("s3cret-token");

        BizException ex = assertThrows(BizException.class, () -> InternalCallGuard.check("s3cret-tokens"));
        assertEquals(10004, ex.getCode());
        assertThrows(BizException.class, () -> InternalCallGuard.check(" s3cret-token"));
    }
}
