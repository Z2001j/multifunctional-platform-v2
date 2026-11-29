package com.mfp.msg.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 消息模板（FR-SYS-05，支持 ${变量} 占位） */
@Data
@TableName("msg_template")
public class Template {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String code;
    private String name;
    /** INBOX / EMAIL(预留) / SMS(预留) */
    private String channel;
    private String content;
    private String status;
    private LocalDateTime createdAt;
}
