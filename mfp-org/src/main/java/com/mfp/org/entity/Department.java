package com.mfp.org.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 部门（path 物化路径；level 1~8，新增校验层级上限） */
@Data
@TableName("org_department")
public class Department {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long parentId;
    private String name;
    private String code;
    private String path;
    private Integer level;
    private String managerId;
    private Integer sortNo;
    private String status;
    private String remark;
    private LocalDateTime createdAt;
}
