package com.mfp.auth.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 登录账号（login_name = 当前短工号；换工号只更新本字段 → 旧号自然失效） */
@Data
@TableName("auth_account")
public class Account {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String empId;
    private String loginName;
    private String passwordHash;
    private Boolean pwdChanged;
    private String status;
    private Integer failCount;
    private LocalDateTime lockUntil;
    private LocalDateTime lastLoginAt;
    private String lastLoginIp;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
