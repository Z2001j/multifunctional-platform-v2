package com.mfp.wf.service;

import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.wf.entity.ProcessAttachment;
import com.mfp.wf.entity.WfFile;
import com.mfp.wf.mapper.ProcessAttachmentMapper;
import com.mfp.wf.mapper.WfFileMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 文件分片合并 / 路径安全 / 归属校验单测（无 Spring 上下文，Mapper 与引擎用最小桩）。
 */
class FileServiceTest {

    private static final String UPLOADER = "10000000001";
    private static final String OTHER = "10000000002";

    private Path tempDir;
    private FileService service;
    private WfFileMapper stub;
    private ProcessAttachmentMapper attachmentMapper;
    private WorkflowEngine engine;
    private final List<WfFile> store = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        tempDir = Files.createTempDirectory("mfp-file-test");
        store.clear();
        stub = Mockito.mock(WfFileMapper.class);
        Mockito.when(stub.insert(Mockito.any(WfFile.class))).thenAnswer(inv -> {
            WfFile entity = inv.getArgument(0);
            if (entity.getId() == null) entity.setId((long) store.size() + 1);
            store.add(entity);
            return 1;
        });
        Mockito.when(stub.updateById(Mockito.any(WfFile.class))).thenReturn(1);
        Mockito.when(stub.selectById(Mockito.any())).thenAnswer(inv -> {
            Object id = inv.getArgument(0);
            return store.stream().filter(f -> String.valueOf(f.getId()).equals(String.valueOf(id)))
                    .findFirst().orElse(null);
        });
        attachmentMapper = mock(ProcessAttachmentMapper.class);
        engine = mock(WorkflowEngine.class);
        service = new FileService(stub, attachmentMapper, engine);
        ReflectionTestUtils.setField(service, "storageDir", tempDir.toString());
    }

    @AfterEach
    void tearDown() throws Exception {
        if (tempDir != null) {
            try (var walk = Files.walk(tempDir)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (Exception ignored) {
                        // 清理失败不影响断言
                    }
                });
            }
        }
    }

    private void writeChunk(String uploadId, int index, String content) throws Exception {
        Path dir = tempDir.resolve("chunks").resolve(uploadId);
        Files.createDirectories(dir);
        Files.write(dir.resolve(index + ".part"), content.getBytes(StandardCharsets.UTF_8));
    }

    private static ProcessAttachment attachment(long fileId) {
        ProcessAttachment a = new ProcessAttachment();
        a.setInstanceId("PI1");
        a.setNodeKey("start");
        a.setFieldKey("files");
        a.setFileId(fileId);
        return a;
    }

    // ───────── 分片上传 / 合并 ─────────

    @Test
    void init_returns_fileId_and_uploadId() {
        Map<String, Object> vo = service.initUpload("report.pdf", 11L, 2, 6L, UPLOADER);
        assertNotNull(vo.get("fileId"));
        assertEquals("1", vo.get("uploadId"));
        assertEquals("UPLOADING", store.get(0).getStatus());
        assertEquals("pdf", store.get(0).getFileType());
    }

    @Test
    void merge_concatenates_chunks_in_order_and_marks_merged() throws Exception {
        service.initUpload("报告.txt", 11L, 2, 6L, UPLOADER);
        writeChunk("1", 0, "hello ");
        writeChunk("1", 1, "world");

        Map<String, Object> vo = service.merge("1", UPLOADER);

        assertEquals(1L, vo.get("fileId"));
        assertEquals(11L, vo.get("fileSize"));
        WfFile saved = store.get(0);
        assertEquals("MERGED", saved.getStatus());
        assertNotNull(saved.getMergedAt());
        assertEquals("hello world", Files.readString(Path.of(saved.getStoragePath()), StandardCharsets.UTF_8));
        assertTrue(Files.exists(Path.of(saved.getStoragePath())));
        // 分片临时目录合并后应被清理
        assertTrue(Files.notExists(tempDir.resolve("chunks").resolve("1")));
    }

    @Test
    void saveChunk_byNonUploader_denied() throws Exception {
        service.initUpload("secret.pdf", 2L, 1, 6L, UPLOADER);

        BizException e = assertThrows(BizException.class, () -> service.saveChunk("1", 0,
                new MockMultipartFile("file", "x.part", "application/octet-stream", "hi".getBytes()), OTHER));

        assertEquals(ErrorCode.A_NO_PERMISSION.getCode(), e.getCode());
        assertFalse(Files.exists(tempDir.resolve("chunks").resolve("1").resolve("0.part")));
    }

    @Test
    void merge_byNonUploader_denied() throws Exception {
        service.initUpload("secret.pdf", 11L, 2, 6L, UPLOADER);
        writeChunk("1", 0, "hello ");
        writeChunk("1", 1, "world");

        assertThrows(BizException.class, () -> service.merge("1", OTHER));

        assertEquals("UPLOADING", store.get(0).getStatus());
    }

    // ───────── 元信息（读取）归属校验 ─────────

    @Test
    void meta_byUnrelatedUser_denied() {
        service.initUpload("secret.pdf", 3L, 1, 6L, UPLOADER);

        BizException e = assertThrows(BizException.class, () -> service.meta(1L, OTHER));

        assertEquals(ErrorCode.A_NO_PERMISSION.getCode(), e.getCode());
    }

    @Test
    void meta_byUploader_allowed() {
        service.initUpload("secret.pdf", 3L, 1, 6L, UPLOADER);

        assertEquals("secret.pdf", service.meta(1L, UPLOADER).get("fileName"));
    }

    @Test
    void meta_byViewerRelatedToProcess_allowed() {
        service.initUpload("secret.pdf", 3L, 1, 6L, UPLOADER);
        when(attachmentMapper.selectList(any())).thenReturn(List.of(attachment(1L)));
        when(engine.canViewAttachment("PI1", "start", "files", OTHER)).thenReturn(true);

        assertEquals("secret.pdf", service.meta(1L, OTHER).get("fileName"));
    }

    @Test
    void meta_byProcessAdmin_allowed() {
        service.initUpload("secret.pdf", 3L, 1, 6L, UPLOADER);
        when(engine.isProcessAdmin(OTHER)).thenReturn(true);

        assertEquals("secret.pdf", service.meta(1L, OTHER).get("fileName"));
    }

    // ───────── 删除归属校验 ─────────

    @Test
    void delete_unreferencedFile_byUploader_allowed() {
        service.initUpload("a.pdf", 3L, 1, 6L, UPLOADER);

        service.delete(1L, UPLOADER);

        WfFileMapper verified = verify(stub);
        verified.deleteById(1L);
    }

    @Test
    void delete_byOtherUser_denied() {
        service.initUpload("a.pdf", 3L, 1, 6L, UPLOADER);

        assertThrows(BizException.class, () -> service.delete(1L, OTHER));

        verify(stub, never()).deleteById(any(java.io.Serializable.class));
    }

    @Test
    void delete_fileAlreadySubmitted_byUploader_denied() {
        service.initUpload("a.pdf", 3L, 1, 6L, UPLOADER);
        when(attachmentMapper.selectCount(any())).thenReturn(1L);

        // 已提交流程的附件属于流程留痕，上传人本人也不能删
        assertThrows(BizException.class, () -> service.delete(1L, UPLOADER));

        verify(stub, never()).deleteById(any(java.io.Serializable.class));
    }

    @Test
    void delete_fileAlreadySubmitted_byAdmin_removesAttachments() {
        service.initUpload("a.pdf", 3L, 1, 6L, UPLOADER);
        when(attachmentMapper.selectCount(any())).thenReturn(1L);
        when(engine.isProcessAdmin(OTHER)).thenReturn(true);

        service.delete(1L, OTHER);

        verify(attachmentMapper).delete(any());
        WfFileMapper verified = verify(stub);
        verified.deleteById(1L);
    }
}
