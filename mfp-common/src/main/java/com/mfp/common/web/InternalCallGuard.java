package com.mfp.common.web;

import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 服务间调用凭证：/api/open/** 不走会话校验（含转派任务、按发起人撤单等写操作），
 * 只接受携带内部令牌的请求。令牌来自配置 mfp.internal-token（生产用环境变量 MFP_INTERNAL_TOKEN 注入），
 * 各服务的 Feign 客户端会自动带上同名请求头。
 *
 * 未配置令牌时不做校验，仅在首次调用时告警：此时开放接口的安全边界完全依赖网络隔离
 * （网关已拒绝转发 /api/open/**，服务端口不得对外暴露）。
 */
public final class InternalCallGuard {

    public static final String HEADER = "X-Internal-Token";

    private static final Logger log = LoggerFactory.getLogger(InternalCallGuard.class);

    private static volatile String expected = "";
    private static final AtomicBoolean WARNED = new AtomicBoolean();

    private InternalCallGuard() {
    }

    public static void configure(String token) {
        expected = token == null ? "" : token.trim();
    }

    public static boolean enabled() {
        return !expected.isEmpty();
    }

    /** 校验失败抛 10004（无权限执行该操作） */
    public static void check(String presented) {
        if (!enabled()) {
            if (WARNED.compareAndSet(false, true)) {
                log.warn("mfp.internal-token 未配置，/api/open/** 未做内部令牌校验，请确保服务端口未对外暴露");
            }
            return;
        }
        if (presented == null || presented.isBlank()
                || !MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), presented.getBytes(StandardCharsets.UTF_8))) {
            throw new BizException(ErrorCode.A_NO_PERMISSION, "接口仅限服务间调用");
        }
    }

    /** 仅供单测恢复初始状态 */
    static void reset() {
        expected = "";
        WARNED.set(false);
    }
}
