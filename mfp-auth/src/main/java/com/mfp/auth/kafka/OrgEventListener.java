package com.mfp.auth.kafka;

import cn.dev33.satoken.stp.StpUtil;
import com.mfp.api.event.OrgEvent;
import com.mfp.common.KafkaTopics;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * 组织事件消费：换工号 → 踢出旧会话（旧短工号失效，FR-AUTH-06）；离职 → 注销会话（FR-AUTH-07）
 */
@Slf4j
@Component
public class OrgEventListener {

    @KafkaListener(topics = KafkaTopics.ORG_EVENT, groupId = "mfp-auth")
    public void onOrgEvent(OrgEvent event) {
        if (event == null || event.getEmpId() == null) {
            return;
        }
        try {
            switch (event.getType()) {
                case OrgEvent.EMP_NO_CHANGED -> StpUtil.kickout(event.getEmpId());
                case OrgEvent.EMP_RESIGNED -> StpUtil.logout(event.getEmpId());
                default -> { /* 其他事件本服务不处理 */ }
            }
            log.info("组织事件已处理: {} {}", event.getType(), event.getEmpId());
        } catch (Exception e) {
            log.warn("组织事件处理失败: {}", e.getMessage());
        }
    }
}
