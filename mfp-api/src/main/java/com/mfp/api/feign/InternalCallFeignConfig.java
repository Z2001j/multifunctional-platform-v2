package com.mfp.api.feign;

import com.mfp.common.web.InternalCallGuard;
import org.springframework.beans.factory.annotation.Value;
import feign.RequestInterceptor;
import org.springframework.context.annotation.Bean;

/**
 * Feign 调用 /api/open/** 时自动带内部令牌（与被调服务的 mfp.internal-token 一致）。
 * 以 @FeignClient(configuration = ...) 方式挂到各客户端上，不加 @Configuration，避免被组件扫描成全局配置。
 */
public class InternalCallFeignConfig {

    @Bean
    public RequestInterceptor internalTokenInterceptor(@Value("${mfp.internal-token:}") String token) {
        return template -> {
            if (token != null && !token.isBlank()) {
                template.header(InternalCallGuard.HEADER, token.trim());
            }
        };
    }
}
