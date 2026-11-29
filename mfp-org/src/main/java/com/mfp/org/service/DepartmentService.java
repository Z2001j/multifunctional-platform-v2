package com.mfp.org.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mfp.api.dto.DepartmentDTO;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.org.entity.Department;
import com.mfp.org.entity.Employee;
import com.mfp.org.mapper.DepartmentMapper;
import com.mfp.org.mapper.EmployeeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 部门服务（FR-DEPT）：8 层树维护/层级查询/管理层查询/成员查询
 */
@Service
@RequiredArgsConstructor
public class DepartmentService {

    public static final int MAX_LEVEL = 8;

    private final DepartmentMapper departmentMapper;
    private final EmployeeMapper employeeMapper;

    public Department byId(Long id) {
        return id == null ? null : departmentMapper.selectById(id);
    }

    public List<Department> all() {
        return departmentMapper.selectList(new LambdaQueryWrapper<Department>()
                .orderByAsc(Department::getSortNo).orderByAsc(Department::getId));
    }

    /** 全量部门树 */
    public List<DepartmentDTO> tree() {
        return buildTree(all(), 0L);
    }

    private List<DepartmentDTO> buildTree(List<Department> all, Long parentId) {
        return all.stream()
                .filter(d -> parentId.equals(d.getParentId()))
                .map(d -> {
                    DepartmentDTO dto = toDto(d);
                    dto.setChildren(buildTree(all, d.getId()));
                    return dto;
                })
                .collect(Collectors.toList());
    }

    @SuppressWarnings("unused")
    private DepartmentDTO toDto(Department d) {
        DepartmentDTO dto = new DepartmentDTO(d.getId(), d.getParentId(), d.getName(), d.getCode(),
                d.getPath(), d.getLevel(), d.getManagerId(), null, d.getSortNo(), d.getStatus(),
                d.getRemark(), null);
        if (d.getManagerId() != null) {
            Employee m = employeeMapper.selectById(d.getManagerId());
            if (m != null) dto.setManagerName(m.getName() + "（" + m.getLongNo() + "）");
        }
        return dto;
    }

    /** 子树内所有部门 ID（含自身），用于成员/查询范围 */
    public Set<Long> subtreeIds(Long deptId) {
        Department d = byId(deptId);
        if (d == null) return Set.of(deptId);
        String prefix = d.getPath();
        return all().stream()
                .filter(x -> x.getPath().startsWith(prefix))
                .map(Department::getId)
                .collect(Collectors.toSet());
    }

    /** 层级查询：上级路径 + 指定深度子树 */
    public Map<String, Object> hierarchy(Long deptId, Integer depth) {
        Department d = byId(deptId);
        if (d == null) throw new BizException(ErrorCode.NOT_FOUND, "部门不存在");
        List<Department> ancestors = new ArrayList<>();
        // path: /1/2/5/ → 逐级向上
        String[] ids = d.getPath().replaceAll("^/|/$", "").split("/");
        for (String s : ids) {
            Department a = byId(Long.parseLong(s));
            if (a != null) ancestors.add(a);
        }
        List<Department> all = all();
        List<DepartmentDTO> subtree = subtreeOf(all, deptId, depth == null ? MAX_LEVEL : depth, d.getLevel());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ancestors", ancestors.stream().map(this::toDto).toList());
        result.put("subtree", subtree);
        return result;
    }

    private List<DepartmentDTO> subtreeOf(List<Department> all, Long rootId, int maxDepth, int rootLevel) {
        List<DepartmentDTO> result = new ArrayList<>();
        for (Department d : all) {
            if (d.getParentId() != null && d.getParentId().equals(rootId)
                    && (d.getLevel() - rootLevel) <= maxDepth) {
                DepartmentDTO dto = toDto(d);
                dto.setChildren(subtreeOf(all, d.getId(), maxDepth, rootLevel));
                result.add(dto);
            }
        }
        return result;
    }

    /** 管理层查询：本部门负责人 → 上级部门负责人 → … → 顶级（FR-DEPT-05） */
    public List<Map<String, Object>> managerChain(Long deptId) {
        Department d = byId(deptId);
        if (d == null) throw new BizException(ErrorCode.NOT_FOUND, "部门不存在");
        List<Map<String, Object>> chain = new ArrayList<>();
        Department cur = d;
        int guard = 0;
        while (cur != null && guard++ < 12) {
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("deptId", cur.getId());
            node.put("deptName", cur.getName());
            node.put("level", cur.getLevel());
            if (cur.getManagerId() != null) {
                Employee m = employeeMapper.selectById(cur.getManagerId());
                if (m != null) {
                    node.put("managerId", m.getId());
                    node.put("managerName", m.getName());
                    node.put("managerLongNo", m.getLongNo());
                    node.put("managerPosition", "部门负责人");
                }
            }
            chain.add(node);
            cur = cur.getParentId() == null || cur.getParentId() == 0 ? null : byId(cur.getParentId());
        }
        return chain;
    }

    // ────────────── 维护（FR-DEPT-01/02） ──────────────
    public Department create(Department req) {
        Department parent = req.getParentId() == null || req.getParentId() == 0 ? null : byId(req.getParentId());
        int level = parent == null ? 1 : parent.getLevel() + 1;
        if (level > MAX_LEVEL) {
            throw new BizException(ErrorCode.O_DEPT_TOO_DEEP, "已达最大层级 " + MAX_LEVEL + " 层，无法再新增下级部门");
        }
        req.setLevel(level);
        req.setPath(parent == null ? "/" : parent.getPath());
        // path 在拿到自增 id 后补全
        departmentMapper.insert(req);
        String path = (parent == null ? "/" : parent.getPath()) + req.getId() + "/";
        req.setPath(path);
        departmentMapper.updateById(req);
        return req;
    }

    public Department update(Department req) {
        Department old = byId(req.getId());
        if (old == null) throw new BizException(ErrorCode.NOT_FOUND, "部门不存在");
        old.setName(req.getName());
        old.setCode(req.getCode());
        old.setManagerId(req.getManagerId());
        old.setSortNo(req.getSortNo());
        old.setStatus(req.getStatus());
        old.setRemark(req.getRemark());
        departmentMapper.updateById(old);
        return old;
    }

    public void delete(Long id) {
        if (departmentMapper.selectCount(new LambdaQueryWrapper<Department>()
                .eq(Department::getParentId, id)) > 0) {
            throw new BizException(ErrorCode.O_DEPT_HAS_CHILDREN);
        }
        if (employeeMapper.selectCount(new LambdaQueryWrapper<Employee>()
                .eq(Employee::getDeptId, id).eq(Employee::getDeleted, false)) > 0) {
            throw new BizException(ErrorCode.O_DEPT_HAS_MEMBERS);
        }
        departmentMapper.deleteById(id);
    }

    /** 部门成员（可选含子部门，FR-DEPT-06） */
    public List<Employee> members(Long deptId, boolean includeChildren) {
        LambdaQueryWrapper<Employee> qw = new LambdaQueryWrapper<Employee>()
                .eq(Employee::getDeleted, false)
                .ne(Employee::getStatus, "RESIGNED")
                .orderByAsc(Employee::getEmpNo);
        if (includeChildren) {
            qw.in(Employee::getDeptId, subtreeIds(deptId));
        } else {
            qw.eq(Employee::getDeptId, deptId);
        }
        return employeeMapper.selectList(qw);
    }
}
