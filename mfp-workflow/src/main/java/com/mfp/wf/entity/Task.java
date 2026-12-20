package com.mfp.wf.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 任务（待办）：PENDING/AGREED/REJECTED/TRANSFERRED/RECALLED/VOIDED */
@Data
@TableName("wf_task")
public class Task {

    @TableId
    private String id;
    private String instanceId;
    private String nodeKey;
    private String nodeName;
    private String assigneeId;
    private String status;
    /** 可用按钮快照（服务端解析，接口据此渲染，越权按钮后端拒绝） */
    private String buttons;
    private LocalDateTime deadline;
    private Integer urgeCount;
    private Long formDataId;
    /** SEQUENCE 依次审批的顺序索引（1 起）；转审链目标等辅助信息 */
    private String targetId;
    private String opinion;
    private LocalDateTime finishedAt;
    private LocalDateTime createdAt;

    /* ---------- 列表展示字段（非表列，由 InstanceQueryService 装配） ---------- */
    @TableField(exist = false)
    private String instanceTitle;
    /** 发起人姓名；取不到时为平台人员 ID */
    @TableField(exist = false)
    private String initiatorName;
    /** 已办动作（AGREE/REJECT/RETURN/TRANSFER），按轨迹识别；识别不到为 null */
    @TableField(exist = false)
    private String action;
}
