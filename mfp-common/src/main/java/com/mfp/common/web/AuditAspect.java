package com.mfp.common.web;

import cn.dev33.satoken.stp.StpUtil;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.time.LocalDateTime;

/**
 * 审计切面：拦截 @Audit 方法，记录操作前后结果并发布审计事件（失败不影响业务）。
 * bizKey 通过注解 key 从入参中提取：可以是参数名（key = "roleId"），也可以是参数的属性路径（key = "req.name"）。
 * 注册为 Bean 后由各服务扫描 com.mfp.common.web 装配；没有 AuditPublisher 的服务自动跳过。
 */
@Slf4j
@Aspect
@Component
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
                        .bizKey(resolveKey(audit.key(), parameterNames(pjp), pjp.getArgs()))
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

    private String[] parameterNames(ProceedingJoinPoint pjp) {
        if (!(pjp.getSignature() instanceof org.aspectj.lang.reflect.MethodSignature ms)) {
            return new String[0];
        }
        String[] names = ms.getParameterNames();
        if (names != null && names.length > 0 && !names[0].startsWith("arg")) {
            return names;
        }
        // AspectJ 在部分代理方式下拿不到真实参数名，回退到反射读取（需 -parameters 编译，父 pom 已开启）
        String[] reflected = new DefaultParameterNameDiscoverer().getParameterNames(ms.getMethod());
        return reflected != null ? reflected : (names != null ? names : new String[0]);
    }

    /**
     * 按参数名取值；带「.」时沿属性路径取值（req.name → 第一个名为 req 的参数的 name 属性）。
     * 参数名或属性不存在时直接把 key 当字面量返回；取到的值为 null 返回 null。
     */
    static String resolveKey(String keyExpr, String[] names, Object[] args) {
        if (keyExpr == null || keyExpr.isBlank()) {
            return null;
        }
        String[] path = keyExpr.split("\\.");
        int idx = -1;
        for (int i = 0; i < names.length; i++) {
            if (names[i].equals(path[0])) {
                idx = i;
                break;
            }
        }
        if (idx < 0 || idx >= args.length) {
            return keyExpr;
        }
        Object current = args[idx];
        try {
            for (int i = 1; i < path.length && current != null; i++) {
                Object next = readProperty(current, path[i]);
                if (next == MISSING) {
                    return keyExpr;
                }
                current = next;
            }
        } catch (Exception e) {
            return keyExpr;
        }
        return current == null ? null : String.valueOf(current);
    }

    private static final Object MISSING = new Object();

    /** 读取 bean 属性：兼容只读属性（无 setter）与 record 风格访问器；属性不存在返回 MISSING */
    private static Object readProperty(Object bean, String name) throws Exception {
        for (PropertyDescriptor pd : Introspector.getBeanInfo(bean.getClass()).getPropertyDescriptors()) {
            if (pd.getName().equals(name)) {
                return pd.getReadMethod() == null ? MISSING : pd.getReadMethod().invoke(bean);
            }
        }
        try {
            return bean.getClass().getMethod(name).invoke(bean);
        } catch (NoSuchMethodException e) {
            return MISSING;
        }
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
