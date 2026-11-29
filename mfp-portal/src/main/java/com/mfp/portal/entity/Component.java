package com.mfp.portal.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 首页组件（组件市场，FR-HOME-01） */
@Data
@TableName("portal_component")
public class Component {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String code;
    private String name;
    private String category;
    private Integer defaultW;
    private String thumbUrl;
    /** TODO / STAT / LINK / NOTICE / CONTACT / PROCESS */
    private String dataSource;
    private String configSchema;
    private String status;
}
