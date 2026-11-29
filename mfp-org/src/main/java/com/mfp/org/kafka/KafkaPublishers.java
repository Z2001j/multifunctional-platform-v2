package com.mfp.org.kafka;

import com.mfp.api.event.OrgEvent;
import com.mfp.common.KafkaTopics;
import com.mfp.common.web.AuditEvent;
import com.mfp.common.web.AuditPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * 组织事件与审计事件发布（Kafka 不可用时告警不阻断业务）
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KafkaPublishers {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final KafkaTemplate<String, AuditEvent> auditTemplate;

    public void publishOrgEvent(OrgEvent event) {
        try {
            kafkaTemplate.send(KafkaTopics.ORG_EVENT, event.getEmpId(), com.mfp.common.json.JsonUtil.toJson(event));
        } catch (Exception e) {
            log.warn("组织事件发送失败({}): {}", event.getType(), e.getMessage());
        }
    }

    public void publishProcessEvent(String type, String bizKey, String payload) {
        try {
            kafkaTemplate.send(KafkaTopics.PROCESS_EVENT, bizKey,
                    com.mfp.common.json.JsonUtil.toJson(java.util.Map.of("type", type, "bizKey", bizKey, "payload", payload)));
        } catch (Exception e) {
            log.warn("流程事件发送失败({}): {}", type, e.getMessage());
        }
    }

    public void publishMetaSync(String msgKey, Object payload) {
        try {
            kafkaTemplate.send(KafkaTopics.META_SYNC, msgKey, com.mfp.common.json.JsonUtil.toJson(payload));
        } catch (Exception e) {
            log.warn("元数据同步事件发送失败: {}", e.getMessage());
        }
    }
}
