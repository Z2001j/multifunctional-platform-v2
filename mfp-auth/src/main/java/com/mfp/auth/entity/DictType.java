package com.mfp.auth.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("sys_dict_type")
public class DictType {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String code;
    private String name;
}
