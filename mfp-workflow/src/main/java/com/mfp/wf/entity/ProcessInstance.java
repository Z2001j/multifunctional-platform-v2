package com.mfp.wf.entity;

import com.baomidou.mybatisplus.annotation.TableField;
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
    /** 发起时快照的表单版本 id（表单升级绑定不影响在途实例） */
    private Long formId;
    private LocalDateTime createdAt;
    private LocalDateTime completedAt;

    /* ---------- 子流程关联（内接子流程挂到触发节点下） ---------- */
    /** 父实例 ID：INNER 子流程非空 */
    private String parentInstanceId;
    /** 根实例 ID：便于任意层级回溯 */
    private String rootInstanceId;
    /** 触发该子流程的主流程节点 key */
    private String triggerNodeKey;

    /* ---------- 列表展示字段（非表列，由 InstanceQueryService 装配） ---------- */
    /** 发起人姓名；取不到时为平台人员 ID */
    @TableField(exist = false)
    private String initiatorName;
    /** 当前节点名称；取不到时为节点 key */
    @TableField(exist = false)
    private String currentNodeName;
}
