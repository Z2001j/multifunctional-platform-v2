package com.mfp.auth.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 权限点：MENU 菜单 / BUTTON 按钮（兼接口鉴权码） */
@Data
@TableName("sys_permission")
public class Permission {

    @TableId
    private Long id;
    private Long parentId;
    private String type;
    private String code;
    private String name;
    private String path;
    private Integer sortNo;
    private String status;
}
