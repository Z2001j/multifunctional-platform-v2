package com.mfp.auth.config;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.router.SaRouter;
import cn.dev33.satoken.stp.StpUtil;
import com.mfp.common.web.InternalCallGuard;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Sa-Token 配置：除登录接口外全部鉴权；启用注解鉴权（@SaCheckPermission）；
 * 开放接口（服务间调用）只认内部令牌
 */
@Configuration
public class SaTokenConfig implements WebMvcConfigurer {

    @Value("${mfp.internal-token:}")
    private String internalToken;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        InternalCallGuard.configure(internalToken);
        registry.addInterceptor(new SaInterceptor(handle -> {
                    SaRouter.match("/api/open/**")
                            .check(r -> InternalCallGuard.check(
                                    SaHolder.getRequest().getHeader(InternalCallGuard.HEADER)));
            SaRouter.match("/**")
                            .notMatch("/api/web/auth/login", "/api/open/**", "/error", "/actuator/**")
                            .check(r -> StpUtil.checkLogin());
                }))
                .addPathPatterns("/**");
    }
}
