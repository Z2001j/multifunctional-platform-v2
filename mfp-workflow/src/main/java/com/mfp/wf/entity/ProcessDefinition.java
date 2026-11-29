package com.mfp.wf.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 流程定义（key+version 唯一；PUBLISHED 后内容只读，修改须另存新版本） */
@Data
@TableName("wf_process_definition")
public class ProcessDefinition {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String procKey;
    private String name;
    private Integer version;
    /** MANUAL / SURVEY / 具体业务类型 */
    private String bizType;
    /** 定义模型 JSON（节点/连线/节点配置） */
    private String content;
    /** DRAFT / PUBLISHED / OFFLINE */
    private String status;
    private Long formId;
    /** 问卷扩展配置（截止时间/匿名开关） */
    private String surveyConfig;
    private String publisherId;
    private LocalDateTime publishedAt;
    private String createdBy;
    private LocalDateTime createdAt;
}
