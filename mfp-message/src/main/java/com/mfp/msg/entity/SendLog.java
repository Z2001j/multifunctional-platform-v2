package com.mfp.msg.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("msg_send_log")
public class SendLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String templateCode;
    private String channel;
    private String empId;
    private String status;
    private Integer retryCount;
    private String error;
    private LocalDateTime createdAt;
}
