package com.mfp.wf.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.R;
import com.mfp.wf.entity.WfFile;
import com.mfp.wf.service.FileService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 文件分片上传 / 下载 / 删除（流程附件）。
 *
 * 流程：init → chunk（多次）→ merge → 提交表单时以 fileId 数组写入 wf_process_attachment
 */
@Slf4j
@RestController
@RequestMapping("/api/web/wf/files")
@RequiredArgsConstructor
public class FileController {

    private final FileService fileService;

    @Data
    public static class InitReq {
        private String fileName;
        private Long fileSize;
        private Integer chunkTotal;
        private Long chunkSize;
    }

    @Data
    public static class MergeReq {
        private String uploadId;
    }

    /** 初始化上传：返回 fileId + uploadId，落 wf_file（status=UPLOADING） */
    @PostMapping("/upload/init")
    public R<Map<String, Object>> init(@RequestBody InitReq req) {
        return R.ok(fileService.initUpload(req.getFileName(), req.getFileSize(),
                req.getChunkTotal(), req.getChunkSize(), StpUtil.getLoginIdAsString()));
    }

    /** 上传单个分片（multipart：file + uploadId + chunkIndex） */
    @PostMapping("/upload/chunk")
    public R<Map<String, Object>> chunk(@RequestParam("file") MultipartFile file,
                                        @RequestParam("uploadId") String uploadId,
                                        @RequestParam("chunkIndex") Integer chunkIndex) {
        StpUtil.checkLogin();
        fileService.saveChunk(uploadId, chunkIndex, file, StpUtil.getLoginIdAsString());
        Map<String, Object> vo = new LinkedHashMap<>();
        vo.put("uploadId", uploadId);
        vo.put("chunkIndex", chunkIndex);
        vo.put("size", file.getSize());
        return R.ok(vo);
    }

    /** 合并分片：返回 fileId / fileName / fileType / fileSize */
    @PostMapping("/upload/merge")
    public R<Map<String, Object>> merge(@RequestBody MergeReq req) {
        return R.ok(fileService.merge(req.getUploadId(), StpUtil.getLoginIdAsString()));
    }

    /** 文件元信息：fileName / fileType / fileSize / status */
    @GetMapping("/{fileId}")
    public R<Map<String, Object>> meta(@PathVariable Long fileId) {
        return R.ok(fileService.meta(fileId, StpUtil.getLoginIdAsString()));
    }

    /**
     * 下载：Content-Disposition: attachment; filename*=UTF-8''<urlencoded>
     * 文件未合并或磁盘缺失时返回业务错误（NOT_FOUND），由全局异常处理器转响应体。
     */
    @GetMapping("/{fileId}/download")
    public ResponseEntity<Resource> download(@PathVariable Long fileId) {
        StpUtil.checkLogin();
        // 读取权限在服务端校验：非上传人且与所属流程无关的用户不能按 fileId 取件
        WfFile f = fileService.requireReadable(fileId, StpUtil.getLoginIdAsString());
        Path path = fileService.pathOf(f);
        Resource resource = new FileSystemResource(path);
        String encoded = URLEncoder.encode(f.getFileName(), StandardCharsets.UTF_8).replace("+", "%20");
        try {
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .contentLength(resource.contentLength())
                    .header("Content-Disposition",
                            "attachment; filename=\"" + encoded + "\"; filename*=UTF-8''" + encoded)
                    .body(resource);
        } catch (IOException e) {
            log.error("下载文件失败: fileId={}", fileId, e);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "文件读取失败: " + e.getMessage());
        }
    }

    /** 删除文件：删记录 + 磁盘文件（合并文件与分片目录） */
    @DeleteMapping("/{fileId}")
    public R<Void> delete(@PathVariable Long fileId) {
        StpUtil.checkLogin();
        fileService.delete(fileId, StpUtil.getLoginIdAsString());
        return R.ok();
    }
}
