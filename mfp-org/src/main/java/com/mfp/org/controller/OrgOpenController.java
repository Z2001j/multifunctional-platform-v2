package com.mfp.org.controller;

import com.mfp.api.dto.DepartmentDTO;
import com.mfp.api.dto.EmployeeDTO;
import com.mfp.common.R;
import com.mfp.org.entity.Employee;
import com.mfp.org.entity.Group;
import com.mfp.org.service.DepartmentService;
import com.mfp.org.service.EmployeeService;
import com.mfp.org.service.GroupService;
import com.mfp.org.service.PositionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 组织域开放接口（服务间调用：workflow/portal 等消费；无会话校验，网关限制来源）
 */
@RestController
@RequestMapping("/api/open/org")
@RequiredArgsConstructor
public class OrgOpenController {

    private final EmployeeService employeeService;
    private final DepartmentService departmentService;
    private final GroupService groupService;
    private final PositionService positionService;

    @GetMapping("/employees/{empId}")
    public R<EmployeeDTO> getEmployee(@PathVariable String empId) {
        return R.ok(toDto(employeeService.detail(empId)));
    }

    @GetMapping("/users/search")
    public R<List<EmployeeDTO>> searchUsers(@RequestParam String keyword,
                                            @RequestParam(defaultValue = "20") int limit) {
        return R.ok(employeeService.search(keyword, limit).stream().map(OrgOpenController::toDto).toList());
    }

    @GetMapping("/employees/batch")
    public R<List<EmployeeDTO>> batchEmployees(@RequestParam List<String> empIds) {
        return R.ok(employeeService.batch(empIds).stream().map(OrgOpenController::toDto).toList());
    }

    @GetMapping("/departments/tree")
    public R<List<DepartmentDTO>> departmentTree() {
        return R.ok(departmentService.tree());
    }

    @GetMapping("/groups/{id}/resolve")
    public R<List<String>> groupMembers(@PathVariable Long id) {
        return R.ok(groupService.resolveMembers(id));
    }

    @GetMapping("/positions")
    public R<?> positions() {
        return R.ok(positionService.all());
    }

    static EmployeeDTO toDto(Employee e) {
        return EmployeeDTO.builder()
                .empId(e.getId())
                .empNo(e.getEmpNo())
                .empNoDisplay(com.mfp.common.id.EmpNoUtil.display(e.getEmpNo()))
                .longNo(e.getLongNo())
                .shortNo(e.getShortNo())
                .name(e.getName())
                .deptId(e.getDeptId() == null ? null : String.valueOf(e.getDeptId()))
                .deptName(e.getDeptName())
                .deptPath(e.getDeptPath())
                .positionId(e.getPositionId())
                .positionName(e.getPositionName())
                .phone(e.getPhone())
                .email(e.getEmail())
                .status(e.getStatus())
                .typeCode(e.getTypeCode())
                .build();
    }
}
