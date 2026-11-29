package com.mfp.portal.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 默认布局模板（FR-HOME-03：按功能/角色/岗位） */
@Data
@TableName("portal_template")
public class Template {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    /** FUNCTION / ROLE / POSITION */
    private String scope;
    private String scopeValue;
    private String layoutJson;
    private String status;
}
