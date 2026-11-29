package com.mfp.common.web;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 审计注解（NFR-06）：标记敏感操作，切面记录操作日志并经 Kafka 投递。
 * key 支持方法参数名引用（需 -parameters 编译），如：@Audit(module="人员管理", action="换工号", key="empId")
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Audit {

    String module();

    String action();

    String key() default "";
}
