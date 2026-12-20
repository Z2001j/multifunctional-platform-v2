package com.mfp.org.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.PageResult;
import com.mfp.common.R;
import com.mfp.common.id.EmpNoUtil;
import com.mfp.common.web.Audit;
import com.mfp.org.entity.EmpNoHistory;
import com.mfp.org.entity.Employee;
import com.mfp.org.entity.TransferLog;
import com.mfp.org.service.EmployeeService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 员工管理（FR-EMP，web 端）
 */
@RestController
@RequestMapping("/api/web/org/employees")
@RequiredArgsConstructor
public class EmployeeController {

    private final EmployeeService employeeService;

    @Data
    public static class ChangeNoReq {
        private Long newEmpNo;
        private String reason;
    }

    @Data
    public static class TransferReq {
        private Long newDeptId;
        private Long newPositionId;
        private LocalDate effectiveDate;
    }

    @Data
    public static class ResignReq {
        private LocalDate leaveDate;
        private String reason;
        /** TRANSFER / TERMINATE（存在未办结待办时必填） */
        private String taskPolicy;
        private String targetEmpId;
    }

    @Data
    public static class NameReq {
        private String name;
        private boolean confirm;
    }

    @GetMapping
    public R<PageResult<Employee>> page(@RequestParam(required = false) String keyword,
                                        @RequestParam(required = false) Long deptId,
                                        @RequestParam(required = false) Long positionId,
                                        @RequestParam(required = false) String status,
                                        @RequestParam(defaultValue = "1") int pageNum,
                                        @RequestParam(defaultValue = "20") int pageSize) {
        return R.ok(employeeService.page(keyword, deptId, positionId, status, pageNum, pageSize));
    }

    @PostMapping
    @SaCheckPermission("emp:create")
    @Audit(module = "人员管理", action = "新增员工", key = "req.name")
    public R<Map<String, Object>> create(@RequestBody Employee req) {
        return R.ok(employeeService.create(req, employeeService.currentOperator()));
    }

    @GetMapping("/{empId}")
    public R<Employee> detail(@PathVariable String empId) {
        return R.ok(employeeService.detail(empId));
    }

    @PutMapping("/{empId}")
    @SaCheckPermission("emp:update")
    @Audit(module = "人员管理", action = "修改员工", key = "empId")
    public R<Employee> update(@PathVariable String empId, @RequestBody Employee req) {
        return R.ok(employeeService.update(empId, req, employeeService.currentOperator()));
    }

    /** 姓名修改：需 confirm=true（前端二次确认），长工号/短工号重算 */
    @PutMapping("/{empId}/name")
    @SaCheckPermission("emp:update")
    @Audit(module = "人员管理", action = "修改姓名", key = "empId")
    public R<Employee> changeName(@PathVariable String empId, @RequestBody NameReq req) {
        if (!req.isConfirm()) {
            throw new BizException(ErrorCode.PARAM_ERROR, "修改姓名需二次确认（confirm=true）");
        }
        return R.ok(employeeService.changeName(empId, req.getName(), employeeService.currentOperator()));
    }

    @PostMapping("/{empId}/change-no")
    @SaCheckPermission("emp:change-no")
    @Audit(module = "人员管理", action = "换工号", key = "empId")
    public R<Map<String, Object>> changeNo(@PathVariable String empId, @RequestBody ChangeNoReq req) {
        if (req.getReason() == null || req.getReason().isBlank()) {
            throw new BizException(ErrorCode.PARAM_ERROR, "换号原因必填");
        }
        return R.ok(employeeService.changeNo(empId, req.getNewEmpNo(), req.getReason(),
                employeeService.currentOperator()));
    }

    @PostMapping("/{empId}/transfer")
    @SaCheckPermission("emp:transfer")
    @Audit(module = "人员管理", action = "转岗", key = "empId")
    public R<Employee> transfer(@PathVariable String empId, @RequestBody TransferReq req) {
        return R.ok(employeeService.transfer(empId, req.getNewDeptId(), req.getNewPositionId(),
                req.getEffectiveDate(), employeeService.currentOperator()));
    }

    @PostMapping("/{empId}/resign")
    @SaCheckPermission("emp:resign")
    @Audit(module = "人员管理", action = "离职处理", key = "empId")
    public R<Employee> resign(@PathVariable String empId, @RequestBody ResignReq req) {
        return R.ok(employeeService.resign(empId, req.getLeaveDate(), req.getReason(),
                req.getTaskPolicy(), req.getTargetEmpId(), employeeService.currentOperator()));
    }

    @PostMapping("/{empId}/resign-cancel")
    @SaCheckPermission("emp:resign")
    @Audit(module = "人员管理", action = "撤销离职", key = "empId")
    public R<Employee> resignCancel(@PathVariable String empId) {
        return R.ok(employeeService.resignCancel(empId, employeeService.currentOperator()));
    }

    /** 离职前预检：未办结待办数（>0 时前端要求选择转交/终止），不执行任何变更 */
    @GetMapping("/{empId}/todo-count")
    @SaCheckPermission("emp:resign")
    public R<Long> todoCount(@PathVariable String empId) {
        return R.ok(employeeService.pendingTodoCount(empId));
    }

    @GetMapping("/{empId}/no-history")
    public R<List<EmpNoHistory>> noHistory(@PathVariable String empId) {
        return R.ok(employeeService.noHistory(empId));
    }

    @GetMapping("/{empId}/transfer-history")
    public R<List<TransferLog>> transferHistory(@PathVariable String empId) {
        return R.ok(employeeService.transferHistory(empId));
    }

    /** 校验工号展示格式（前端换号对话框预检用） */
    @GetMapping("/check-no")
    public R<Map<String, Object>> checkNo(@RequestParam String empNo) {
        boolean valid = EmpNoUtil.isValid(empNo);
        return R.ok(Map.of("valid", valid));
    }
}
