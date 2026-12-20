package com.mfp.common.web;

import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.beans.factory.ObjectProvider;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 审计切面：@Audit 方法调用后发布审计事件，成功/失败都记录，审计失败不影响业务结果。
 * bizKey 支持直接参数名（key = "roleId"）和嵌套属性（key = "req.name"）。
 */
class AuditAspectTest {

    public static class NameReq {
        private final String name;

        public NameReq(String name) {
            this.name = name;
        }

        public String getName() {
            return name;
        }
    }

    public static class Target {
        @Audit(module = "测试", action = "新增", key = "req.name")
        public String create(NameReq req) {
            if (req == null) {
                throw new IllegalArgumentException("boom");
            }
            return "ok:" + req.getName();
        }

        @Audit(module = "测试", action = "删除", key = "id")
        public String delete(Long id) {
            return "deleted";
        }
    }

    private List<AuditEvent> events = new ArrayList<>();

    @SuppressWarnings("unchecked")
    private Target proxy(AuditPublisher publisher) {
        ObjectProvider<AuditPublisher> provider = new ObjectProvider<>() {
            @Override
            public AuditPublisher getObject() {
                return publisher;
            }

            @Override
            public AuditPublisher getObject(Object... args) {
                return publisher;
            }

            @Override
            public AuditPublisher getIfAvailable() {
                return publisher;
            }

            @Override
            public AuditPublisher getIfUnique() {
                return publisher;
            }
        };
        AspectJProxyFactory factory = new AspectJProxyFactory(new Target());
        factory.setProxyTargetClass(true);
        factory.addAspect(new AuditAspect(provider));
        return factory.getProxy();
    }

    @Test
    void 成功调用_发布一条成功事件_嵌套属性作bizKey() {
        Target target = proxy(events::add);

        String result = target.create(new NameReq("张三"));

        assertEquals("ok:张三", result);
        assertEquals(1, events.size());
        AuditEvent e = events.get(0);
        assertEquals("测试", e.getModule());
        assertEquals("新增", e.getAction());
        assertEquals("张三", e.getBizKey());
        assertTrue(e.isSuccess());
        assertNull(e.getErrorMsg());
        assertNotNull(e.getAt());
    }

    @Test
    void 成功调用_直接参数名作bizKey() {
        Target target = proxy(events::add);

        target.delete(42L);

        assertEquals("42", events.get(0).getBizKey());
    }

    @Test
    void 业务异常_发布失败事件_并原样抛出() {
        Target target = proxy(events::add);

        assertThrows(IllegalArgumentException.class, () -> target.create(null));

        assertEquals(1, events.size());
        AuditEvent e = events.get(0);
        assertFalse(e.isSuccess());
        assertEquals("boom", e.getErrorMsg());
        assertNull(e.getBizKey());
    }

    @Test
    void 审计发布异常_不影响业务结果() {
        Target target = proxy(event -> {
            throw new IllegalStateException("kafka down");
        });

        assertDoesNotThrow(() -> assertEquals("ok:李四", target.create(new NameReq("李四"))));
    }

    @Test
    void key未命中参数名_作为字面量返回() {
        assertEquals("固定值", AuditAspect.resolveKey("固定值", new String[0], new Object[0]));
        assertNull(AuditAspect.resolveKey("", new String[0], new Object[0]));
        assertNull(AuditAspect.resolveKey("id", new String[]{"id"}, new Object[]{null}));
        assertEquals("req.name", AuditAspect.resolveKey("req.name", new String[]{"other"}, new Object[]{"x"}));
        // 属性不存在：字面量
        assertEquals("req.noSuch", AuditAspect.resolveKey("req.noSuch", new String[]{"req"}, new Object[]{new NameReq("a")}));
        // 属性存在但为 null：null
        assertNull(AuditAspect.resolveKey("req.name", new String[]{"req"}, new Object[]{new NameReq(null)}));
    }
}
