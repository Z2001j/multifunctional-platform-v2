package com.mfp.wf.service;

import com.mfp.wf.entity.WfFile;
import com.mfp.wf.mapper.WfFileMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 文件分片合并 / 路径安全单测（无 Spring 上下文，Mapper 用最小桩）。
 */
class FileServiceTest {

    private Path tempDir;
    private FileService service;
    private final List<WfFile> store = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        tempDir = Files.createTempDirectory("mfp-file-test");
        store.clear();
        WfFileMapper stub = Mockito.mock(WfFileMapper.class);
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
        service = new FileService(stub);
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

    @Test
    void init_returns_fileId_and_uploadId() {
        Map<String, Object> vo = service.initUpload("report.pdf", 11L, 2, 6L, "10000000001");
        assertNotNull(vo.get("fileId"));
        assertEquals("1", vo.get("uploadId"));
        assertEquals("UPLOADING", store.get(0).getStatus());
        assertEquals("pdf", store.get(0).getFileType());
    }

    @Test
    void merge_concatenates_chunks_in_order_and_marks_merged() throws Exception {
        service.initUpload("报告.txt", 11L, 2, 6L, "10000000001");
        writeChunk("1", 0, "hello ");
        writeChunk("1", 1, "world");

        Map<String, Object> vo = service.merge("1");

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
}
