package com.mfp.common.web;

/**
 * 审计事件发布器：由各服务实现（Kafka 投递，message 服务消费落库）
 */
public interface AuditPublisher {

    void publish(AuditEvent event);
}
