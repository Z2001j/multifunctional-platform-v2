package com.mfp.wf.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 元数据绑定：表单字段 ↔ 业务表字段（FR-WF-07） */
@Data
@TableName("wf_meta_binding")
public class MetaBinding {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long definitionId;
    private String formKey;
    private String fieldKey;
    private String bizTable;
    private String bizColumn;
    /** ON_APPROVE / ON_NODE */
    private String syncMode;
    private String status;
}
