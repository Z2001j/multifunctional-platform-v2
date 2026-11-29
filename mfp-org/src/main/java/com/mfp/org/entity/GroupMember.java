package com.mfp.org.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("org_group_member")
public class GroupMember {

    private Long groupId;
    private String empId;
}
