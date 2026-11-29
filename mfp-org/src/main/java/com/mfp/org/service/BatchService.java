package com.mfp.org.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.id.EmpNoUtil;
import com.mfp.common.json.JsonUtil;
import com.mfp.org.entity.Employee;
import com.mfp.org.entity.ImportLog;
import com.mfp.org.excel.ExcelHelper;
import com.mfp.org.mapper.EmployeeMapper;
import com.mfp.org.mapper.ImportLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.time.LocalDate;
import java.util.*;

/**
 * 批量处理（FR-EMP-04 批量换工号 / FR-EMP-07 员工导入）：
 * 向导模式：上传 → 逐行校验 → 预览确认 → 分批执行（单行失败不影响其他行）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BatchService {

    private final ExcelHelper excelHelper;
    private final ImportLogMapper importLogMapper;
    private final EmployeeMapper employeeMapper;
    private final EmployeeService employeeService;
    private final DepartmentService departmentService;
    private final PositionService positionService;

    public byte[] template(String bizType) {
        if ("BATCH_CHANGE_NO".equals(bizType)) {
            return excelHelper.template(ExcelHelper.CHANGE_NO_HEADERS);
        }
        return excelHelper.template(ExcelHelper.IMPORT_EMP_HEADERS);
    }

    // ────────────── 批量换工号 ──────────────
    public Map<String, Object> validateChangeNo(MultipartFile file, String operator) {
        List<Map<String, String>> rows = excelHelper.parse(safe(file));
        List<Map<String, Object>> report = new ArrayList<>();
        List<Map<String, Object>> validRows = new ArrayList<>();
        int ok = 0, fail = 0;

        for (Map<String, String> row : rows) {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("row", row.get("_row"));
            String oldNoStr = row.getOrDefault("旧工号", "").trim();
            String newNoStr = row.getOrDefault("新工号", "").trim();
            String reason = row.getOrDefault("换号原因", "").trim();
            line.put("oldEmpNo", oldNoStr);
            line.put("newEmpNo", newNoStr);
            line.put("reason", reason);
            try {
                if (oldNoStr.isEmpty()) throw new BizException(ErrorCode.PARAM_ERROR, "旧工号必填");
                if (reason.isEmpty()) throw new BizException(ErrorCode.PARAM_ERROR, "换号原因必填");
                long oldNo = EmpNoUtil.parse(oldNoStr);
                Employee emp = employeeMapper.selectOne(new LambdaQueryWrapper<Employee>()
                        .eq(Employee::getEmpNo, oldNo).eq(Employee::getDeleted, false));
                if (emp == null) throw new BizException(ErrorCode.PARAM_ERROR, "旧工号不存在");
                if (!"ACTIVE".equals(emp.getStatus())) throw new BizException(ErrorCode.PARAM_ERROR, "员工已离职");
                line.put("empId", emp.getId());
                line.put("empName", emp.getName());
                long newNo;
                if (newNoStr.isEmpty()) {
                    newNo = -1; // 自动取号，执行时生成
                } else {
                    newNo = EmpNoUtil.parse(newNoStr);
                    Long exists = employeeMapper.selectCount(new LambdaQueryWrapper<Employee>()
                            .eq(Employee::getEmpNo, newNo).ne(Employee::getId, emp.getId()));
                    if (exists != null && exists > 0) {
                        throw new BizException(ErrorCode.PARAM_ERROR, "新工号 " + EmpNoUtil.display(newNo) + " 已被占用");
                    }
                }
                line.put("resolvedNewEmpNo", newNo);
                line.put("ok", true);
                ok++;
                validRows.add(line);
            } catch (Exception e) {
                line.put("ok", false);
                line.put("reason2", e.getMessage());
                line.put("error", e.getMessage());
                fail++;
            }
            report.add(line);
        }

        ImportLog logEntity = saveBatch("BATCH_CHANGE_NO", rows.size(), ok, fail, validRows, report, operator);
        return result(logEntity, report);
    }

    /** 执行批量换工号：无外层事务 → 每行复用 EmployeeService 的独立事务（单行失败不影响其他行） */
    public Map<String, Object> executeChangeNo(String batchNo, String operator) {
        ImportLog batch = requireBatch(batchNo, "BATCH_CHANGE_NO");
        batch.setStatus("EXECUTING");
        importLogMapper.updateById(batch);

        List<Map<String, Object>> rows = JsonUtil.fromJson(batch.getPayload(),
                new com.fasterxml.jackson.core.type.TypeReference<>() {
                });
        int success = 0, fail = 0;
        List<Map<String, Object>> results = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("row", row.get("row"));
            line.put("empName", row.get("empName"));
            try {
                String empId = String.valueOf(row.get("empId"));
                String newNoStr = String.valueOf(row.get("resolvedNewEmpNo"));
                Long newNo = "-1".equals(newNoStr) ? null : Long.valueOf(newNoStr);
                Map<String, Object> resp = employeeService.changeNo(empId, newNo,
                        String.valueOf(row.get("reason")), operator);
                line.put("result", resp);
                line.put("ok", true);
                success++;
            } catch (Exception e) {
                line.put("ok", false);
                line.put("error", e.getMessage());
                fail++;
            }
            results.add(line);
        }
        batch.setSuccess(success);
        batch.setFail(fail);
        batch.setStatus(fail > 0 && success == 0 ? "FAILED" : "EXECUTED");
        batch.setPayload(JsonUtil.toJson(results));
        importLogMapper.updateById(batch);
        return result(batch, results);
    }

    // ────────────── 员工导入 ──────────────
    public Map<String, Object> validateImport(MultipartFile file, String operator) {
        List<Map<String, String>> rows = excelHelper.parse(safe(file));
        List<Map<String, Object>> report = new ArrayList<>();
        List<Map<String, Object>> validRows = new ArrayList<>();
        int ok = 0, fail = 0;

        for (Map<String, String> row : rows) {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("row", row.get("_row"));
            String name = row.getOrDefault("姓名", "").trim();
            String phone = row.getOrDefault("手机号码", "").trim();
            String email = row.getOrDefault("邮箱", "").trim();
            String deptName = row.getOrDefault("部门", "").trim();
            String posName = row.getOrDefault("岗位", "").trim();
            String birth = row.getOrDefault("出生年月", "").trim();
            String hire = row.getOrDefault("入职日期", "").trim();
            line.put("name", name);
            line.put("phone", phone);
            try {
                if (name.isEmpty()) throw new BizException(ErrorCode.PARAM_ERROR, "姓名必填");
                com.mfp.org.entity.Employee probe = new com.mfp.org.entity.Employee();
                probe.setName(name);
                if (!phone.isEmpty()) probe.setPhone(phone);
                if (!email.isEmpty()) probe.setEmail(email);
                // 唯一性预检
                if (!phone.isEmpty() && employeeMapper.selectCount(new LambdaQueryWrapper<Employee>()
                        .eq(Employee::getPhone, phone)) > 0) {
                    throw new BizException(ErrorCode.PARAM_ERROR, "手机号已存在");
                }
                if (!email.isEmpty() && employeeMapper.selectCount(new LambdaQueryWrapper<Employee>()
                        .eq(Employee::getEmail, email)) > 0) {
                    throw new BizException(ErrorCode.PARAM_ERROR, "邮箱已存在");
                }
                if (!deptName.isEmpty()) {
                    Optional<com.mfp.org.entity.Department> dept = departmentService.all().stream()
                            .filter(d -> d.getName().equals(deptName)).findFirst();
                    if (dept.isEmpty()) throw new BizException(ErrorCode.PARAM_ERROR, "部门不存在: " + deptName);
                    line.put("deptId", dept.get().getId());
                }
                if (!posName.isEmpty()) {
                    Optional<com.mfp.org.entity.Position> pos = positionService.all().stream()
                            .filter(p -> p.getName().equals(posName)).findFirst();
                    if (pos.isEmpty()) throw new BizException(ErrorCode.PARAM_ERROR, "岗位不存在: " + posName);
                    line.put("positionId", pos.get().getId());
                }
                if (!birth.isEmpty()) line.put("birthDate", LocalDate.parse(birth).toString());
                if (!hire.isEmpty()) line.put("hireDate", LocalDate.parse(hire).toString());
                line.put("address", row.getOrDefault("地址", "").trim());
                line.put("email", email);
                line.put("ok", true);
                ok++;
                validRows.add(line);
            } catch (java.time.format.DateTimeParseException e) {
                line.put("ok", false);
                line.put("error", "日期格式错误，应为 yyyy-MM-dd");
                fail++;
            } catch (Exception e) {
                line.put("ok", false);
                line.put("error", e.getMessage());
                fail++;
            }
            report.add(line);
        }
        ImportLog logEntity = saveBatch("IMPORT_EMP", rows.size(), ok, fail, validRows, report, operator);
        return result(logEntity, report);
    }

    public Map<String, Object> executeImport(String batchNo, String operator) {
        ImportLog batch = requireBatch(batchNo, "IMPORT_EMP");
        batch.setStatus("EXECUTING");
        importLogMapper.updateById(batch);

        List<Map<String, Object>> rows = JsonUtil.fromJson(batch.getPayload(),
                new com.fasterxml.jackson.core.type.TypeReference<>() {
                });
        int success = 0, fail = 0;
        List<Map<String, Object>> results = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("row", row.get("row"));
            line.put("name", row.get("name"));
            try {
                Employee req = new Employee();
                req.setName(String.valueOf(row.get("name")));
                req.setPhone(row.get("phone") == null || String.valueOf(row.get("phone")).isBlank()
                        ? null : String.valueOf(row.get("phone")));
                req.setEmail(row.get("email") == null || String.valueOf(row.get("email")).isBlank()
                        ? null : String.valueOf(row.get("email")));
                req.setAddress(row.get("address") == null ? null : String.valueOf(row.get("address")));
                if (row.get("deptId") != null) req.setDeptId(Long.valueOf(String.valueOf(row.get("deptId"))));
                if (row.get("positionId") != null) req.setPositionId(Long.valueOf(String.valueOf(row.get("positionId"))));
                if (row.get("birthDate") != null) req.setBirthDate(LocalDate.parse(String.valueOf(row.get("birthDate"))));
                if (row.get("hireDate") != null) req.setHireDate(LocalDate.parse(String.valueOf(row.get("hireDate"))));
                Map<String, Object> resp = employeeService.create(req, operator);
                line.put("result", resp);
                line.put("ok", true);
                success++;
            } catch (Exception e) {
                line.put("ok", false);
                line.put("error", e.getMessage());
                fail++;
            }
            results.add(line);
        }
        batch.setSuccess(success);
        batch.setFail(fail);
        batch.setStatus(fail > 0 && success == 0 ? "FAILED" : "EXECUTED");
        batch.setPayload(JsonUtil.toJson(results));
        importLogMapper.updateById(batch);
        return result(batch, results);
    }

    /** 任务记录列表 */
    public List<ImportLog> tasks(String bizType) {
        LambdaQueryWrapper<ImportLog> qw = new LambdaQueryWrapper<ImportLog>().orderByDesc(ImportLog::getId);
        if (bizType != null && !bizType.isBlank()) qw.eq(ImportLog::getBizType, bizType);
        qw.last("LIMIT 100");
        return importLogMapper.selectList(qw);
    }

    // ────────────── 内部 ──────────────
    private ImportLog saveBatch(String bizType, int total, int ok, int fail,
                                List<Map<String, Object>> validRows, List<Map<String, Object>> report, String operator) {
        ImportLog logEntity = new ImportLog();
        logEntity.setBatchNo("BATCH" + System.currentTimeMillis());
        logEntity.setBizType(bizType);
        logEntity.setTotal(total);
        logEntity.setSuccess(ok);
        logEntity.setFail(fail);
        logEntity.setStatus("VALIDATED");
        logEntity.setPayload(JsonUtil.toJson(validRows));
        logEntity.setErrors(JsonUtil.toJson(report));
        logEntity.setOperatorId(operator);
        importLogMapper.insert(logEntity);
        return logEntity;
    }

    private ImportLog requireBatch(String batchNo, String bizType) {
        ImportLog batch = importLogMapper.selectOne(new LambdaQueryWrapper<ImportLog>()
                .eq(ImportLog::getBatchNo, batchNo).eq(ImportLog::getBizType, bizType));
        if (batch == null) throw new BizException(ErrorCode.NOT_FOUND, "批次不存在");
        return batch;
    }

    private Map<String, Object> result(ImportLog batch, List<Map<String, Object>> report) {
        return Map.of("batchNo", batch.getBatchNo(), "status", batch.getStatus(),
                "total", batch.getTotal(), "success", batch.getSuccess(),
                "fail", batch.getFail(), "report", report);
    }

    private InputStream safe(MultipartFile file) {
        try {
            return file.getInputStream();
        } catch (Exception e) {
            throw new BizException(ErrorCode.PARAM_ERROR, "文件读取失败");
        }
    }
}
