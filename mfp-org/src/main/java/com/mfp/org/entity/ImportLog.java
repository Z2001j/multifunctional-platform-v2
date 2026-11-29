package com.mfp.org.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 导入/批量换号批次（payload 存校验通过的行 JSON，执行时读取） */
@Data
@TableName("emp_import_log")
public class ImportLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String batchNo;
    /** IMPORT_EMP / BATCH_CHANGE_NO / EXPORT_EMP */
    private String bizType;
    private Integer total;
    private Integer success;
    private Integer fail;
    /** VALIDATED / EXECUTING / EXECUTED / FAILED */
    private String status;
    private String payload;
    private String errors;
    private String operatorId;
    private LocalDateTime createdAt;
}
