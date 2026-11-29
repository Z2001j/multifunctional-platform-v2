package com.mfp.common.web;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 审计事件（经 Kafka mfp-audit → mfp-message 落库 sys_operation_log）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditEvent {

    private String module;
    private String action;
    private String bizKey;
    private String detail;
    private String empId;
    private String ip;
    private boolean success;
    private String errorMsg;
    private LocalDateTime at;
}
