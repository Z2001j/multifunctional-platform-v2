package com.mfp.org.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.mfp.common.R;
import com.mfp.common.web.Audit;
import com.mfp.org.entity.ImportLog;
import com.mfp.org.excel.ExcelHelper;
import com.mfp.org.service.BatchService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 导入导出（FR-EMP-04/07）：批量换工号与员工导入共用向导模式
 */
@RestController
@RequestMapping("/api/web/org")
@RequiredArgsConstructor
public class BatchController {

    private final BatchService batchService;
    private final ExcelHelper excelHelper;

    @GetMapping("/import-template")
    @SaCheckPermission("emp:import")
    public ResponseEntity<byte[]> template(@RequestParam(defaultValue = "IMPORT_EMP") String bizType) {
        byte[] data = batchService.template(bizType);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=template.xlsx")
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(data);
    }

    @PostMapping("/change-no/batch-validate")
    @SaCheckPermission("emp:batch-change-no")
    public R<Map<String, Object>> validateChangeNo(@RequestParam("file") MultipartFile file) {
        return R.ok(batchService.validateChangeNo(file, operator()));
    }

    @PostMapping("/change-no/batch-execute")
    @SaCheckPermission("emp:batch-change-no")
    @Audit(module = "人员管理", action = "批量换工号执行", key = "batchNo")
    public R<Map<String, Object>> executeChangeNo(@RequestParam String batchNo) {
        return R.ok(batchService.executeChangeNo(batchNo, operator()));
    }

    @PostMapping("/import/validate")
    @SaCheckPermission("emp:import")
    public R<Map<String, Object>> validateImport(@RequestParam("file") MultipartFile file) {
        return R.ok(batchService.validateImport(file, operator()));
    }

    @PostMapping("/import/execute")
    @SaCheckPermission("emp:import")
    @Audit(module = "人员管理", action = "员工导入执行", key = "batchNo")
    public R<Map<String, Object>> executeImport(@RequestParam String batchNo) {
        return R.ok(batchService.executeImport(batchNo, operator()));
    }

    /** 任务记录列表（页面 23） */
    @GetMapping("/import-tasks")
    public R<List<ImportLog>> tasks(@RequestParam(required = false) String bizType) {
        return R.ok(batchService.tasks(bizType));
    }

    private String operator() {
        try {
            return cn.dev33.satoken.stp.StpUtil.getLoginIdAsString();
        } catch (Exception e) {
            return "system";
        }
    }
}
