package com.mfp.msg.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("msg_message_receiver")
public class MessageReceiver {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long messageId;
    private String empId;
    private Boolean readFlag;
    private LocalDateTime readAt;
}
