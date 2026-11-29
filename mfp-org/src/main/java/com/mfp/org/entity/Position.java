package com.mfp.org.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("org_position")
public class Position {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private String code;
    private String status;
    private String remark;
}
