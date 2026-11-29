package com.mfp.msg.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 操作日志（全平台审计，经 Kafka mfp-audit 汇聚落库，NFR-06 不可删） */
@Data
@TableName("sys_operation_log")
public class OperationLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String module;
    private String action;
    private String bizKey;
    private String detail;
    private String empId;
    private String ip;
    private Boolean success;
    private String errorMsg;
    private LocalDateTime createdAt;
}
