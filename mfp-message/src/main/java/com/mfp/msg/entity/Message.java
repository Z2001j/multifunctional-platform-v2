package com.mfp.msg.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 站内信（模板渲染后落库） */
@Data
@TableName("msg_message")
public class Message {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String templateCode;
    private String title;
    private String content;
    private String bizType;
    private String bizKey;
    private String senderId;
    private LocalDateTime createdAt;
}
