package com.mfp.auth.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("sys_dict_item")
public class DictItem {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String typeCode;
    private String label;
    private String value;
    private Integer sortNo;
    private String status;
}
