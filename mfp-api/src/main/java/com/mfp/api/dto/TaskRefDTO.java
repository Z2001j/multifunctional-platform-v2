package com.mfp.api.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 流程任务引用（离职处理：转交/终止时使用） */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TaskRefDTO {

    private String taskId;
    private String instanceId;
    private String title;
}
