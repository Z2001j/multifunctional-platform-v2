package com.mfp.wf.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.wf.entity.ProcessAttachment;
import com.mfp.wf.entity.WfFile;
import com.mfp.wf.mapper.ProcessAttachmentMapper;
import com.mfp.wf.mapper.WfFileMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 文件分片上传与本地落盘（FR-RUN 附件）。
 *
 * 目录约定（{mfp.file.storage-dir} 默认 ./data/files）：
 * - 分片临时目录：{storage-dir}/chunks/{uploadId}/{chunkIndex}.part
 * - 合并后文件  ：{storage-dir}/merged/{fileId}/{fileName}
 *
 * uploadId 即 wf_file.id 的字符串形式（简单可回溯，无需额外会话表）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileService {

    private static final String STATUS_UPLOADING = "UPLOADING";
    private static final String STATUS_MERGED = "MERGED";

    private final WfFileMapper fileMapper;
    private final ProcessAttachmentMapper attachmentMapper;
    private final WorkflowEngine engine;

    /** 本地文件存储根目录 */
    @Value("${mfp.file.storage-dir:./data/files}")
    private String storageDir;

    // ────────────────────── 上传：初始化 ──────────────────────

    /**
     * 初始化上传：写入 wf_file（status=UPLOADING），返回 fileId / uploadId。
     *
     * @param fileName   原始文件名
     * @param fileSize   文件总字节数（可空，空则由 chunkSize*chunkTotal 估算）
     * @param chunkTotal 分片总数
     * @param chunkSize  单片大小（字节）
     * @param uploaderId 上传人（当前登录人）
     */
    @Transactional
    public Map<String, Object> initUpload(String fileName, Long fileSize, Integer chunkTotal,
                                          Long chunkSize, String uploaderId) {
        if (fileName == null || fileName.isBlank()) {
            throw new BizException(ErrorCode.PARAM_ERROR, "fileName 必填");
        }
        if (chunkTotal == null || chunkTotal < 1) {
            throw new BizException(ErrorCode.PARAM_ERROR, "chunkTotal 必须大于 0");
        }
        WfFile file = new WfFile();
        file.setFileName(sanitizeName(fileName));
        file.setFileType(extOf(fileName));
        file.setFileSize(fileSize == null || fileSize < 0 ? 0L : fileSize);
        file.setChunkTotal(chunkTotal);
        file.setChunkSize(chunkSize == null || chunkSize < 0 ? 0L : chunkSize);
        file.setStatus(STATUS_UPLOADING);
        file.setUploaderId(uploaderId);
        file.setCreatedAt(LocalDateTime.now());
        fileMapper.insert(file);

        String uploadId = String.valueOf(file.getId());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("fileId", file.getId());
        result.put("uploadId", uploadId);
        return result;
    }

    // ────────────────────── 上传：分片 ──────────────────────

    /**
     * 保存单个分片到 {storage-dir}/chunks/{uploadId}/{chunkIndex}.part。
     *
     * @param uploadId   init 返回的 uploadId
     * @param chunkIndex 分片序号，0 起
     * @param file       分片内容
     * @param operatorId 当前操作人（须为该文件的上传人）
     */
    public void saveChunk(String uploadId, Integer chunkIndex, MultipartFile file, String operatorId) {
        if (uploadId == null || uploadId.isBlank()) {
            throw new BizException(ErrorCode.PARAM_ERROR, "uploadId 必填");
        }
        if (chunkIndex == null || chunkIndex < 0) {
            throw new BizException(ErrorCode.PARAM_ERROR, "chunkIndex 必须为非负整数");
        }
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_ERROR, "分片文件为空");
        }
        WfFile meta = requireFile(parseUploadId(uploadId));
        requireUploadOwner(meta, operatorId);
        if (STATUS_MERGED.equals(meta.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "该文件已合并完成，不可继续上传分片");
        }
        Path dir = chunkDir(uploadId);
        try {
            Files.createDirectories(dir);
            Path part = dir.resolve(chunkIndex + ".part");
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, part, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            log.error("保存分片失败: uploadId={}, chunkIndex={}", uploadId, chunkIndex, e);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "分片保存失败: " + e.getMessage());
        }
    }

    // ────────────────────── 上传：合并 ──────────────────────

    /**
     * 合并分片：按 chunkIndex 顺序拼接写入 {storage-dir}/merged/{fileId}/{fileName}，
     * 并更新 wf_file（status=MERGED / storage_path / merged_at / 真实 file_size）。
     *
     * @param uploadId init 返回的 uploadId
     * @param operatorId 当前操作人（须为该文件的上传人）
     * @return fileId / fileName / fileType / fileSize
     */
    @Transactional
    public Map<String, Object> merge(String uploadId, String operatorId) {
        if (uploadId == null || uploadId.isBlank()) {
            throw new BizException(ErrorCode.PARAM_ERROR, "uploadId 必填");
        }
        Long fileId = parseUploadId(uploadId);
        WfFile meta = requireFile(fileId);
        requireUploadOwner(meta, operatorId);
        if (STATUS_MERGED.equals(meta.getStatus()) && meta.getStoragePath() != null) {
            // 幂等：重复 merge 直接返回既有结果
            return mergeResult(meta);
        }
        int total = meta.getChunkTotal() == null ? 0 : meta.getChunkTotal();
        if (total < 1) {
            throw new BizException(ErrorCode.PARAM_ERROR, "分片总数非法: " + total);
        }
        Path chunkDir = chunkDir(uploadId);
        Path mergedDir = mergedDir(fileId);
        Path target = mergedDir.resolve(safeName(meta.getFileName()));
        long written = 0L;
        try {
            Files.createDirectories(mergedDir);
            try (OutputStream out = Files.newOutputStream(target)) {
                for (int i = 0; i < total; i++) {
                    Path part = chunkDir.resolve(i + ".part");
                    if (!Files.exists(part)) {
                        throw new BizException(ErrorCode.PARAM_ERROR, "缺少分片 " + i + "，无法合并");
                    }
                    written += Files.copy(part, out);
                }
            }
        } catch (BizException e) {
            deleteQuietly(target);
            throw e;
        } catch (IOException e) {
            deleteQuietly(target);
            log.error("合并分片失败: uploadId={}", uploadId, e);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "分片合并失败: " + e.getMessage());
        }

        meta.setStoragePath(target.toAbsolutePath().toString());
        meta.setFileSize(written);
        meta.setStatus(STATUS_MERGED);
        meta.setMergedAt(LocalDateTime.now());
        fileMapper.updateById(meta);

        // 合并成功后清理分片临时目录（失败不影响主流程）
        deleteRecursively(chunkDir);
        return mergeResult(meta);
    }

    // ────────────────────── 查询 / 下载 / 删除 ──────────────────────

    public WfFile requireFile(Long fileId) {
        WfFile f = fileId == null ? null : fileMapper.selectById(fileId);
        if (f == null) throw new BizException(ErrorCode.NOT_FOUND, "文件不存在: " + fileId);
        return f;
    }

    /** 文件元信息：fileName / fileType / fileSize / status（读取权限与下载一致） */
    public Map<String, Object> meta(Long fileId, String viewerId) {
        WfFile f = requireReadable(fileId, viewerId);
        Map<String, Object> vo = new LinkedHashMap<>();
        vo.put("fileId", f.getId());
        vo.put("fileName", f.getFileName());
        vo.put("fileType", f.getFileType());
        vo.put("fileSize", f.getFileSize());
        vo.put("status", f.getStatus());
        vo.put("uploaderId", f.getUploaderId());
        vo.put("createdAt", f.getCreatedAt());
        vo.put("mergedAt", f.getMergedAt());
        return vo;
    }

    /**
     * 读取权限（元信息/下载）：上传人本人、流程管理员，或对附件所属流程（节点+字段）可见的用户。
     * fileId 是连续自增整数，只靠登录态会让任何用户按 id 枚举他人附件。
     */
    public WfFile requireReadable(Long fileId, String viewerId) {
        WfFile f = requireFile(fileId);
        if (isOwnerOrAdmin(f, viewerId)) return f;
        List<ProcessAttachment> refs = attachmentMapper.selectList(new LambdaQueryWrapper<ProcessAttachment>()
                .eq(ProcessAttachment::getFileId, fileId));
        for (ProcessAttachment a : refs) {
            if (engine.canViewAttachment(a.getInstanceId(), a.getNodeKey(), a.getFieldKey(), viewerId)) return f;
        }
        throw new BizException(ErrorCode.A_NO_PERMISSION, "无权访问该附件");
    }

    /** 批量查文件（附件列表拼装用） */
    public Map<Long, WfFile> mapByIds(List<Long> fileIds) {
        if (fileIds == null || fileIds.isEmpty()) return Map.of();
        List<WfFile> files = fileMapper.selectList(new LambdaQueryWrapper<WfFile>()
                .in(WfFile::getId, fileIds));
        Map<Long, WfFile> result = new LinkedHashMap<>();
        for (WfFile f : files) result.put(f.getId(), f);
        return result;
    }

    /** 下载用的本地路径；文件不存在或未合并时抛业务异常（Controller 转 404） */
    public Path pathOf(WfFile file) {
        if (file == null) throw new BizException(ErrorCode.NOT_FOUND, "文件不存在");
        if (!STATUS_MERGED.equals(file.getStatus()) || file.getStoragePath() == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "文件尚未上传完成: " + file.getId());
        }
        // 兜底：storage_path 为空时按约定路径回算
        Path p = Paths.get(file.getStoragePath());
        if (!Files.exists(p)) {
            Path fallback = mergedDir(file.getId()).resolve(safeName(file.getFileName()));
            if (!Files.exists(fallback)) {
                throw new BizException(ErrorCode.NOT_FOUND, "文件已不存在于存储中: " + file.getId());
            }
            return fallback;
        }
        return p;
    }

    /**
     * 删除文件：删 wf_file 记录 + 磁盘文件（合并文件与分片目录）。
     * 已提交流程的附件是流程留痕：仅流程管理员可删，并同步清理 wf_process_attachment 关联。
     */
    @Transactional
    public void delete(Long fileId, String operatorId) {
        WfFile f = requireFile(fileId);
        boolean admin = engine.isProcessAdmin(operatorId);
        if (!admin && !operatorId.equals(f.getUploaderId())) {
            throw new BizException(ErrorCode.A_NO_PERMISSION, "无权删除他人上传的文件");
        }
        long referenced = attachmentMapper.selectCount(new LambdaQueryWrapper<ProcessAttachment>()
                .eq(ProcessAttachment::getFileId, fileId));
        if (referenced > 0 && !admin) {
            throw new BizException(ErrorCode.CONFLICT, "附件已提交流程，不能删除");
        }
        if (f.getStoragePath() != null && !f.getStoragePath().isBlank()) {
            deleteQuietly(Paths.get(f.getStoragePath()));
        }
        deleteQuietly(mergedDir(fileId));
        deleteRecursively(chunkDir(String.valueOf(fileId)));
        attachmentMapper.delete(new LambdaQueryWrapper<ProcessAttachment>()
                .eq(ProcessAttachment::getFileId, fileId));
        fileMapper.deleteById(fileId);
    }

    // ────────────────────── 归属校验 ──────────────────────

    /** 上传人本人或流程管理员 */
    private boolean isOwnerOrAdmin(WfFile f, String userId) {
        return userId != null && (userId.equals(f.getUploaderId()) || engine.isProcessAdmin(userId));
    }

    /** 上传期写入（分片/合并）仅限上传人本人或流程管理员 */
    private void requireUploadOwner(WfFile meta, String operatorId) {
        if (!isOwnerOrAdmin(meta, operatorId)) {
            throw new BizException(ErrorCode.A_NO_PERMISSION, "无权操作他人上传的文件");
        }
    }

    // ────────────────────── 内部工具 ──────────────────────

    private Map<String, Object> mergeResult(WfFile meta) {
        Map<String, Object> vo = new LinkedHashMap<>();
        vo.put("fileId", meta.getId());
        vo.put("fileName", meta.getFileName());
        vo.put("fileType", meta.getFileType());
        vo.put("fileSize", meta.getFileSize());
        return vo;
    }

    private Long parseUploadId(String uploadId) {
        try {
            return Long.valueOf(uploadId.trim());
        } catch (NumberFormatException e) {
            throw new BizException(ErrorCode.PARAM_ERROR, "uploadId 非法: " + uploadId);
        }
    }

    private Path root() {
        String dir = storageDir == null || storageDir.isBlank() ? "./data/files" : storageDir;
        return Paths.get(dir).toAbsolutePath().normalize();
    }

    private Path chunkDir(String uploadId) {
        return root().resolve("chunks").resolve(guard(uploadId));
    }

    private Path mergedDir(Long fileId) {
        return root().resolve("merged").resolve(String.valueOf(fileId));
    }

    /** 防止 uploadId 携带路径分隔符造成目录穿越 */
    private String guard(String uploadId) {
        String s = uploadId == null ? "" : uploadId.replaceAll("[^A-Za-z0-9_\\-]", "");
        if (s.isEmpty()) throw new BizException(ErrorCode.PARAM_ERROR, "uploadId 非法");
        return s;
    }

    /** 落盘用的文件名：去掉路径分隔符与危险字符 */
    private String safeName(String fileName) {
        String s = sanitizeName(fileName);
        return s.replaceAll("[^\\p{L}\\p{N}._-]", "_");
    }

    private String sanitizeName(String fileName) {
        String s = fileName == null ? "" : fileName.trim();
        int idx = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
        if (idx >= 0) s = s.substring(idx + 1);
        if (s.isBlank()) s = "file";
        return s.length() > 200 ? s.substring(s.length() - 200) : s;
    }

    /** 取扩展名（小写，不含点）；无扩展名返回 application/octet-stream */
    private String extOf(String fileName) {
        int idx = fileName == null ? -1 : fileName.lastIndexOf('.');
        if (idx < 0 || idx == fileName.length() - 1) return "application/octet-stream";
        return fileName.substring(idx + 1).toLowerCase();
    }

    private void deleteQuietly(Path path) {
        if (path == null) return;
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            log.warn("删除文件失败: {}", path, e);
        }
    }

    private void deleteRecursively(Path dir) {
        if (dir == null || !Files.exists(dir)) return;
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(this::deleteQuietly);
        } catch (IOException e) {
            log.warn("删除目录失败: {}", dir, e);
        }
    }
}
