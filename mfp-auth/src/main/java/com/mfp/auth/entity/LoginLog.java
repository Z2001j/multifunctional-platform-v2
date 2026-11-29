package com.mfp.auth.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sys_login_log")
public class LoginLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String loginName;
    private String empId;
    private Boolean success;
    private String ip;
    private String userAgent;
    private String message;
    private LocalDateTime createdAt;
}
