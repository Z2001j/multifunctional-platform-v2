package com.mfp.org.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("emp_transfer_log")
public class TransferLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String empId;
    private Long oldDeptId;
    private Long newDeptId;
    private Long oldPositionId;
    private Long newPositionId;
    private LocalDate effectiveDate;
    private String operatorId;
    private LocalDateTime createdAt;
}
