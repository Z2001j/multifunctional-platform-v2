package com.mfp.wf.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 流程实例 */
@Data
@TableName("wf_process_instance")
public class ProcessInstance {

    @TableId
    private String id;
    /** 锁定的定义版本（在途实例始终按此版本执行） */
    private Long definitionId;
    private String bizType;
    private String bizId;
    private String title;
    private String initiatorId;
    /** RUNNING / COMPLETED / TERMINATED / CANCELLED */
    private String status;
    private String currentNode;
    private String prevNode;
    private Long formDataId;
    private LocalDateTime createdAt;
    private LocalDateTime completedAt;
}
