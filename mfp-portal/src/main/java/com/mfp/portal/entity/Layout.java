package com.mfp.portal.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 个人布局（按槽位 DEFAULT/FOCUS/REPORT，FR-HOME-02/05） */
@Data
@TableName("portal_layout")
public class Layout {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String empId;
    private String slot;
    /** {cols:12, widgets:[{code,x,y,w,h,props}]} */
    private String layoutJson;
    private Boolean isCurrent;
    private LocalDateTime updatedAt;
}
