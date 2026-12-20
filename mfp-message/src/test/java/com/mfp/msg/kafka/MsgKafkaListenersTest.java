package com.mfp.msg.kafka;

import com.mfp.common.json.JsonUtil;
import com.mfp.common.web.AuditEvent;
import com.mfp.msg.entity.OperationLog;
import com.mfp.msg.mapper.OperationLogMapper;
import com.mfp.msg.service.MessageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 审计事件落库单测（NFR-06）：字段按表列长度截断，坏消息只告警不中断消费。
 */
@ExtendWith(MockitoExtension.class)
class MsgKafkaListenersTest {

    @Mock private MessageService messageService;
    @Mock private OperationLogMapper operationLogMapper;
    @Mock private KafkaTemplate<String, AuditEvent> auditTemplate;

    @InjectMocks private MsgKafkaListeners listeners;

    @Test
    void 审计事件_超长字段按列长截断后落库() {
        String json = JsonUtil.toJson(AuditEvent.builder()
                .module("流程管理").action("同意").bizKey("k".repeat(80)).detail("d".repeat(600))
                .empId("10000000001").ip("127.0.0.1").success(false)
                .errorMsg("e".repeat(800)).at(LocalDateTime.of(2026, 12, 20, 10, 0)).build());

        listeners.onAudit(json);

        ArgumentCaptor<OperationLog> captor = ArgumentCaptor.forClass(OperationLog.class);
        verify(operationLogMapper).insert(captor.capture());
        OperationLog log = captor.getValue();
        assertEquals("流程管理", log.getModule());
        assertEquals(64, log.getBizKey().length());
        assertEquals(500, log.getDetail().length());
        assertEquals(500, log.getErrorMsg().length());
        assertEquals(Boolean.FALSE, log.getSuccess());
        assertEquals(LocalDateTime.of(2026, 12, 20, 10, 0), log.getCreatedAt());
    }

    @Test
    void 审计事件_正常长度_原样落库() {
        String json = JsonUtil.toJson(AuditEvent.builder()
                .module("流程管理").action("同意").bizKey("PI1").detail("流程管理/同意")
                .empId("10000000001").success(true).at(LocalDateTime.now()).build());

        listeners.onAudit(json);

        ArgumentCaptor<OperationLog> captor = ArgumentCaptor.forClass(OperationLog.class);
        verify(operationLogMapper).insert(captor.capture());
        assertEquals("PI1", captor.getValue().getBizKey());
        assertNull(captor.getValue().getErrorMsg());
    }

    @Test
    void 坏消息_不落库也不抛出() {
        assertDoesNotThrow(() -> listeners.onAudit("not-json"));

        verify(operationLogMapper, never()).insert(any(OperationLog.class));
    }
}
