package com.mfp.wf.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 表单数据（读取时按字段级权限裁剪） */
@Data
@TableName("wf_form_data")
public class FormData {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long formId;
    private String instanceId;
    private String taskId;
    private String data;
    private Integer version;
    private String updatedBy;
    private LocalDateTime updatedAt;
}
