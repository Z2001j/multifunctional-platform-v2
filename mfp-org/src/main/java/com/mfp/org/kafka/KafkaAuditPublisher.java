package com.mfp.org.kafka;

import com.mfp.common.KafkaTopics;
import com.mfp.common.web.AuditEvent;
import com.mfp.common.web.AuditPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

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
