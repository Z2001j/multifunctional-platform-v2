package com.mfp.msg.kafka;

import com.mfp.common.KafkaTopics;
import com.mfp.common.web.AuditEvent;
import com.mfp.common.web.AuditPublisher;
import com.mfp.msg.entity.OperationLog;
import com.mfp.msg.mapper.OperationLogMapper;
import com.mfp.msg.service.MessageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Kafka 消费：
 * mfp-msg-send → 模板渲染落站内信（FR-WF-08）
 * mfp-audit → 审计日志落库（NFR-06）
 */
@Slf4j
@Component
@RequiredArgsConstructor
@SuppressWarnings("unchecked")
public class MsgKafkaListeners {

    private final MessageService messageService;
    private final OperationLogMapper operationLogMapper;
    private final KafkaTemplate<String, AuditEvent> auditTemplate;

    @KafkaListener(topics = KafkaTopics.MSG_SEND, groupId = "mfp-message")
    public void onMsgSend(String raw) {
        try {
            Map<String, Object> body = com.mfp.common.json.JsonUtil.fromJson(raw, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
            String template = String.valueOf(body.get("template"));
            Map<String, Object> context = (Map<String, Object>) body.get("context");
            messageService.sendByTemplate(template, context);
        } catch (Exception e) {
            log.warn("消息事件处理失败: {}", e.getMessage());
        }
    }

    @KafkaListener(topics = KafkaTopics.AUDIT, groupId = "mfp-message")
    public void onAudit(String raw) {
        try {
            AuditEvent event = com.mfp.common.json.JsonUtil.fromJson(raw, AuditEvent.class);
            OperationLog entry = new OperationLog();
            entry.setModule(cut(event.getModule(), 32));
            entry.setAction(cut(event.getAction(), 64));
            entry.setBizKey(cut(event.getBizKey(), 64));
            entry.setDetail(cut(event.getDetail(), 500));
            entry.setEmpId(event.getEmpId());
            entry.setIp(cut(event.getIp(), 64));
            entry.setSuccess(event.isSuccess());
            // 异常信息可能很长（如 SQL 报错），超过列长会让整条审计丢失
            entry.setErrorMsg(cut(event.getErrorMsg(), 500));
            entry.setCreatedAt(event.getAt());
            operationLogMapper.insert(entry);
        } catch (Exception e) {
            log.warn("审计日志落库失败: {}", e.getMessage());
        }
    }

    /** 按 sys_operation_log 列长度截断 */
    static String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
