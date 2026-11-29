package com.mfp.org.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.mfp.api.dto.DepartmentDTO;
import com.mfp.common.R;
import com.mfp.common.web.Audit;
import com.mfp.org.entity.Department;
import com.mfp.org.entity.Employee;
import com.mfp.org.service.DepartmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 部门管理（FR-DEPT）
 */
@RestController
@RequestMapping("/api/web/org/departments")
@RequiredArgsConstructor
public class DepartmentController {

    private final DepartmentService departmentService;

    @GetMapping("/tree")
    public R<List<DepartmentDTO>> tree() {
        return R.ok(departmentService.tree());
    }

    @PostMapping
    @SaCheckPermission("dept:create")
    @Audit(module = "部门管理", action = "新增部门", key = "req.name")
    public R<Department> create(@RequestBody Department req) {
        return R.ok(departmentService.create(req));
    }

    @PutMapping("/{id}")
    @SaCheckPermission("dept:update")
    @Audit(module = "部门管理", action = "修改部门", key = "id")
    public R<Department> update(@PathVariable Long id, @RequestBody Department req) {
        req.setId(id);
        return R.ok(departmentService.update(req));
    }

    @DeleteMapping("/{id}")
    @SaCheckPermission("dept:delete")
    @Audit(module = "部门管理", action = "删除部门", key = "id")
    public R<Void> delete(@PathVariable Long id) {
        departmentService.delete(id);
        return R.ok();
    }

    /** 层级查询（FR-DEPT-04）：上级路径 + 指定深度子树 */
    @GetMapping("/{id}/hierarchy")
    public R<Map<String, Object>> hierarchy(@PathVariable Long id,
                                            @RequestParam(required = false) Integer depth) {
        return R.ok(departmentService.hierarchy(id, depth));
    }

    /** 管理层查询（FR-DEPT-05）：负责人链条 */
    @GetMapping("/{id}/managers")
    public R<List<Map<String, Object>>> managers(@PathVariable Long id) {
        return R.ok(departmentService.managerChain(id));
    }

    /** 部门成员（FR-DEPT-06） */
    @GetMapping("/{id}/members")
    public R<List<Employee>> members(@PathVariable Long id,
                                     @RequestParam(defaultValue = "false") boolean includeChildren) {
        return R.ok(departmentService.members(id, includeChildren));
    }
}
