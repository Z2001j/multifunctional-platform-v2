package com.mfp.wf.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 问卷发送目标（FR-WF-05） */
@Data
@TableName("wf_survey_target")
public class SurveyTarget {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String instanceId;
    private String empId;
    private String status;
    private LocalDateTime submittedAt;
}
