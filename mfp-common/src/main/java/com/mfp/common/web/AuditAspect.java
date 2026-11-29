package com.mfp.common.web;

import cn.dev33.satoken.stp.StpUtil;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * 审计切面：拦截 @Audit 方法，记录操作前后结果并发布审计事件（失败不影响业务）。
 * bizKey 通过注解 key 指定的参数名从入参中提取。
 */
@Slf4j
@Aspect
public class AuditAspect {

    private final ObjectProvider<AuditPublisher> publisher;

    public AuditAspect(ObjectProvider<AuditPublisher> publisher) {
        this.publisher = publisher;
    }

    @Around("@annotation(audit)")
    public Object around(ProceedingJoinPoint pjp, Audit audit) throws Throwable {
        Object result = null;
        Throwable error = null;
        try {
            result = pjp.proceed();
            return result;
        } catch (Throwable t) {
            error = t;
            throw t;
        } finally {
            try {
                AuditEvent event = AuditEvent.builder()
                        .module(audit.module())
                        .action(audit.action())
                        .bizKey(extractKey(audit.key(), pjp))
                        .detail(audit.module() + "/" + audit.action())
                        .empId(currentEmpId())
                        .ip(currentIp())
                        .success(error == null)
                        .errorMsg(error == null ? null : error.getMessage())
                        .at(LocalDateTime.now())
                        .build();
                AuditPublisher p = publisher.getIfAvailable();
                if (p != null) {
                    p.publish(event);
                }
            } catch (Exception ex) {
                log.warn("审计事件发布失败: {}", ex.getMessage());
            }
        }
    }

    private String extractKey(String keyExpr, ProceedingJoinPoint pjp) {
        if (keyExpr == null || keyExpr.isBlank()) {
            return null;
        }
        String[] names = pjp.getSignature() instanceof org.aspectj.lang.reflect.MethodSignature ms
                ? ms.getParameterNames() : new String[0];
        Object[] args = pjp.getArgs();
        for (int i = 0; i < names.length; i++) {
            if (names[i].equals(keyExpr) && i < args.length) {
                return String.valueOf(args[i]);
            }
        }
        // key 未命中参数名时，直接作为字面量返回
        return keyExpr;
    }

    private String currentEmpId() {
        try {
            Object loginId = StpUtil.getLoginIdDefaultNull();
            return loginId == null ? null : String.valueOf(loginId);
        } catch (Exception e) {
            return null;
        }
    }

    private String currentIp() {
        try {
            RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
            if (attrs == null) {
                return null;
            }
            Map<String, String> headers = new HashMap<>();
            Object nativeReq = attrs.resolveReference(RequestAttributes.REFERENCE_REQUEST);
            if (nativeReq instanceof jakarta.servlet.http.HttpServletRequest req) {
                String xff = req.getHeader("X-Forwarded-For");
                return xff != null ? xff.split(",")[0].trim() : req.getRemoteAddr();
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }
}
