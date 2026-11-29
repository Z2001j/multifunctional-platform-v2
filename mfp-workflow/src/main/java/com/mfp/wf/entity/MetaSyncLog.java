package com.mfp.wf.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("wf_meta_sync_log")
public class MetaSyncLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String instanceId;
    private Long bindingId;
    /** SENT / SYNC_OK / SYNC_FAIL */
    private String status;
    private Integer retryCount;
    private String payload;
    private String error;
    private LocalDateTime createdAt;
}
