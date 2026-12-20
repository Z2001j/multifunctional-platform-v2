package com.mfp.wf.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 文件（分片上传 + 合并落盘）。
 * status：UPLOADING 分片上传中 / MERGED 已合并可下载
 */
@Data
@TableName("wf_file")
public class WfFile {

    @TableId(type = IdType.AUTO)
    private Long id;
    /** 原始文件名 */
    private String fileName;
    /** 扩展名 / mime */
    private String fileType;
    /** 文件总字节数 */
    private Long fileSize;
    /** 合并后落盘路径 */
    private String storagePath;
    /** 分片总数 */
    private Integer chunkTotal;
    /** 单片大小（字节） */
    private Long chunkSize;
    /** UPLOADING / MERGED */
    private String status;
    private String uploaderId;
    private LocalDateTime createdAt;
    private LocalDateTime mergedAt;
}
