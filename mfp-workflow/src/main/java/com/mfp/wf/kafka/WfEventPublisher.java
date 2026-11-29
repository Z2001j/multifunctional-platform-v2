package com.mfp.wf.kafka;

import com.mfp.common.KafkaTopics;
import com.mfp.common.web.AuditEvent;
import com.mfp.common.web.AuditPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 流程域事件发布：mfp-todo（待办）、mfp-msg-send（消息）、mfp-process-event（流程）、mfp-meta-sync（同步）
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WfEventPublisher {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final KafkaTemplate<String, AuditEvent> auditTemplate;

    /** 待办生成（供角标/推送） */
    public void todoCreated(String taskId, String empId, String title) {
        send(KafkaTopics.TODO, taskId, Map.of(
                "type", "TASK_CREATED", "taskId", taskId, "empId", empId, "title", title));
    }

    public void todoCancelled(String taskId, String empId) {
        send(KafkaTopics.TODO, taskId, Map.of(
                "type", "TASK_CANCELLED", "taskId", taskId, "empId", empId));
    }

    /** 按模板发送消息（message 服务渲染落库） */
    public void sendMessage(String templateCode, Map<String, Object> context) {
        send(KafkaTopics.MSG_SEND, String.valueOf(System.nanoTime()), Map.of(
                "template", templateCode, "context", context));
    }

    public void processEvent(String type, String bizKey, Map<String, Object> payload) {
        Map<String, Object> body = new java.util.HashMap<>(payload == null ? Map.of() : payload);
        body.put("type", type);
        send(KafkaTopics.PROCESS_EVENT, bizKey, body);
    }

    /** 元数据同步事件（业务模块消费落库，FR-WF-07） */
    public void metaSync(String bizKey, Map<String, Object> payload) {
        send(KafkaTopics.META_SYNC, bizKey, payload);
    }

    private void send(String topic, String key, Object body) {
        try {
            kafkaTemplate.send(topic, key, com.mfp.common.json.JsonUtil.toJson(body));
        } catch (Exception e) {
            log.warn("事件发送失败({}): {}", topic, e.getMessage());
        }
    }
}
