package com.mfp.wf.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 流程附件关联：某实例的某个节点某个附件字段引用了哪个文件。
 * 同一 (instance_id, node_key, field_key) 下提交时整体替换（驳回重传语义）。
 */
@Data
@TableName("wf_process_attachment")
public class ProcessAttachment {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String instanceId;
    /** 提交节点 key */
    private String nodeKey;
    /** 表单字段 key（ATTACHMENT 型字段） */
    private String fieldKey;
    /** → wf_file.id */
    private Long fileId;
    private String uploaderId;
    private LocalDateTime uploadedAt;
}
