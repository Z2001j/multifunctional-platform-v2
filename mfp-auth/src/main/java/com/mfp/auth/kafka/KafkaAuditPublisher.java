package com.mfp.auth.kafka;

import com.mfp.api.event.OrgEvent;
import com.mfp.common.KafkaTopics;
import com.mfp.common.web.AuditEvent;
import com.mfp.common.web.AuditPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * 审计事件经 Kafka 投递（message 服务消费落库）；Kafka 不可用时仅告警不影响业务
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KafkaAuditPublisher implements AuditPublisher {

    private final KafkaTemplate<String, String> kafkaTemplate;

    @Override
    public void publish(AuditEvent event) {
        try {
            kafkaTemplate.send(KafkaTopics.AUDIT, String.valueOf(System.nanoTime()), com.mfp.common.json.JsonUtil.toJson(event));
        } catch (Exception e) {
            log.warn("审计事件发送失败: {}", e.getMessage());
        }
    }
}
