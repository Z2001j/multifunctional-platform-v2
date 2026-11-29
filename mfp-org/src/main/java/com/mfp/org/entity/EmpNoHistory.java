package com.mfp.org.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 换工号记录（不可删，NFR-06） */
@Data
@TableName("emp_no_history")
public class EmpNoHistory {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String empId;
    private Long oldEmpNo;
    private Long newEmpNo;
    private String oldLongNo;
    private String newLongNo;
    private String oldShortNo;
    private String newShortNo;
    private String reason;
    private String operatorId;
    private String batchNo;
    private LocalDateTime createdAt;
}
