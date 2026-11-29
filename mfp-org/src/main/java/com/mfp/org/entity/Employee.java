package com.mfp.org.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 员工档案（id = 11位平台人员ID，终身不变；工号三件套为可变展示属性） */
@Data
@TableName("emp_employee")
public class Employee {

    @TableId
    private String id;
    private Long empNo;
    private String longNo;
    private String shortNo;
    private String name;
    private String namePinyin;
    private LocalDate birthDate;
    private String address;
    private String phone;
    private String email;
    private Long deptId;
    private Long positionId;
    /** WAIT_ASSIGN / ACTIVE / RESIGNED */
    private String status;
    private LocalDate hireDate;
    private LocalDate leaveDate;
    private String leaveReason;
    private String typeCode;

    @Version
    private Integer version;

    private Boolean deleted;

    private String createdBy;
    private LocalDateTime createdAt;
    private String updatedBy;
    private LocalDateTime updatedAt;

    @TableField(exist = false)
    private String deptName;
    @TableField(exist = false)
    private String deptPath;
    @TableField(exist = false)
    private String positionName;
}
