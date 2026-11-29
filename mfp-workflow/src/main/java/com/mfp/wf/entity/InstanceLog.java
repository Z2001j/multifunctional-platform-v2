package com.mfp.wf.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 流转历史（不可删） */
@Data
@TableName("wf_instance_log")
public class InstanceLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String instanceId;
    private String nodeKey;
    private String nodeName;
    private String action;
    private String operatorId;
    private String targetId;
    private String opinion;
    private LocalDateTime createdAt;
}
