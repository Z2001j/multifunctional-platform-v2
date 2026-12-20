package com.mfp.wf.config;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.router.SaRouter;
import cn.dev33.satoken.stp.StpInterface;
import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.exception.NotLoginException;
import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.mfp.common.R;
import com.mfp.common.web.InternalCallGuard;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/**
 * Sa-Token + MyBatis-Plus 配置（权限码读取共享会话；开放接口只认内部令牌）
 */
@Configuration
public class WfConfig implements WebMvcConfigurer {

    @Value("${mfp.internal-token:}")
    private String internalToken;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        InternalCallGuard.configure(internalToken);
        registry.addInterceptor(new SaInterceptor(handle -> {
                    SaRouter.match("/api/open/**")
                            .check(r -> InternalCallGuard.check(
                                    SaHolder.getRequest().getHeader(InternalCallGuard.HEADER)));
                    SaRouter.match("/api/web/**")
                            .notMatch("/error", "/actuator/**")
                            .check(r -> StpUtil.checkLogin());
                }))
                .addPathPatterns("/**");
    }

    @Bean
    public StpInterface stpInterface() {
        return new StpInterface() {
            @Override
            @SuppressWarnings("unchecked")
            public List<String> getPermissionList(Object loginId, String loginType) {
                Object v = StpUtil.getSessionByLoginId(loginId).get("perms");
                return v instanceof List<?> l ? (List<String>) l : List.of();
            }

            @Override
            @SuppressWarnings("unchecked")
            public List<String> getRoleList(Object loginId, String loginType) {
                Object v = StpUtil.getSessionByLoginId(loginId).get("roles");
                return v instanceof List<?> l ? (List<String>) l : List.of();
            }
        };
    }

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.POSTGRE_SQL));
        return interceptor;
    }

    @Order(Ordered.HIGHEST_PRECEDENCE)
    @RestControllerAdvice
    static class NotLoginHandler {
        @ExceptionHandler(NotLoginException.class)
        public R<Void> notLogin(NotLoginException e) {
            return R.fail(10003, "未登录或会话已过期");
        }
    }
}
