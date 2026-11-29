package com.mfp.org.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 群组：MANUAL 手动圈选 / RULE 规则圈选 */
@Data
@TableName("org_group")
public class Group {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private String code;
    private String type;
    /** RULE 型条件 JSON：{"deptId":3,"positionId":2,"includeChildren":true} */
    private String ruleExpr;
    private String ownerId;
    private String status;
    private LocalDateTime createdAt;
}
