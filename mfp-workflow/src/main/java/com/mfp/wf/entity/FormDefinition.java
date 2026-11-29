package com.mfp.wf.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 表单定义（JSON Schema，字段 key 供元数据绑定） */
@Data
@TableName("wf_form_definition")
public class FormDefinition {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String formKey;
    private String name;
    private Integer version;
    /** schema JSON：fields[]{key,label,type,required,min,max,options...} */
    @com.baomidou.mybatisplus.annotation.TableField("schema_json")
    private String schemaJson;
    private String status;
    private String creatorId;
    private LocalDateTime createdAt;
}
