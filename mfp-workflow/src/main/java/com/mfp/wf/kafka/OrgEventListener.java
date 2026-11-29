package com.mfp.wf.kafka;

import com.fasterxml.jackson.core.type.TypeReference;
import com.mfp.api.event.OrgEvent;
import com.mfp.common.json.JsonUtil;
import com.mfp.wf.service.WorkflowEngine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 组织事件消费（离职处理联动，FR-EMP-05）：
 * taskPolicy=TRANSFER → 全部待办转交 targetEmpId；TERMINATE → 撤单其发起的全部运行中实例
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrgEventListener {

    private final WorkflowEngine engine;

    @KafkaListener(topics = "mfp-org-event", groupId = "mfp-workflow")
    public void onOrgEvent(String raw) {
        OrgEvent event = raw == null ? null : com.mfp.common.json.JsonUtil.fromJson(raw, OrgEvent.class);
        if (event == null || !OrgEvent.EMP_RESIGNED.equals(event.getType())
                || event.getEmpId() == null) {
            return;
        }
        Map<String, Object> payload = event.getPayload() == null ? Map.of()
                : JsonUtil.fromJson(event.getPayload(), new TypeReference<Map<String, Object>>() {
                });
        String policy = String.valueOf(payload.getOrDefault("taskPolicy", ""));
        String target = String.valueOf(payload.getOrDefault("targetEmpId", ""));
        String empId = event.getEmpId();
        try {
            switch (policy) {
                case "TRANSFER" -> {
                    if (target.isBlank() || "null".equals(target)) {
                        log.warn("离职转交缺少目标人员: {}", empId);
                        return;
                    }
                    int n = engine.reassignAll(empId, target);
                    log.info("离职转交完成: {} → {}，共 {} 个待办", empId, target, n);
                }
                case "TERMINATE" -> {
                    int n = engine.terminateAllByInitiator(empId, "发起人离职，流程单终止");
                    log.info("离职终止完成: {}，共 {} 个实例撤单", empId, n);
                }
                default -> log.info("离职未指定待办处理策略: {}", empId);
            }
        } catch (Exception e) {
            log.warn("离职待办处理失败({}): {}", empId, e.getMessage());
        }
    }
}
