package com.mfp.auth.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.mfp.auth.entity.DictItem;
import com.mfp.auth.entity.DictType;
import com.mfp.auth.entity.LoginLog;
import com.mfp.auth.entity.Permission;
import com.mfp.auth.entity.Role;
import com.mfp.auth.service.SysAdminService;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.R;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 系统管理接口（FR-SYS）：角色/权限/字典/登录日志
 */
@RestController
@RequestMapping("/api/web/sys")
@RequiredArgsConstructor
public class SysController {

    private final SysAdminService service;

    // ───────── 角色 ─────────
    @GetMapping("/roles")
    public R<List<Role>> roles() {
        return R.ok(service.roles());
    }

    @PostMapping("/roles")
    @SaCheckPermission("sys:role:manage")
    public R<Role> createRole(@RequestBody Role role) {
        return R.ok(service.createRole(role));
    }

    @PutMapping("/roles/{id}")
    @SaCheckPermission("sys:role:manage")
    public R<Role> updateRole(@PathVariable Long id, @RequestBody Role role) {
        role.setId(id);
        return R.ok(service.updateRole(role));
    }

    @DeleteMapping("/roles/{id}")
    @SaCheckPermission("sys:role:manage")
    public R<Void> deleteRole(@PathVariable Long id) {
        service.deleteRole(id);
        return R.ok();
    }

    @PostMapping("/roles/{id}/permissions")
    @SaCheckPermission("sys:role:manage")
    public R<Void> bindPermissions(@PathVariable Long id, @RequestBody Map<String, List<Long>> body) {
        service.bindPermissions(id, required(body.get("permIds"), "permIds"));
        return R.ok();
    }

    @GetMapping("/roles/{id}/permissions")
    public R<List<Long>> permissionsOfRole(@PathVariable Long id) {
        return R.ok(service.permissionsOfRole(id));
    }

    /** 覆盖式绑定：字段名取 empIds，兼容曾经传 userIds 的前端（否则会被当成空列表，把角色下的人全部移除） */
    @PostMapping("/roles/{id}/users")
    @SaCheckPermission("sys:role:manage")
    public R<Void> bindUsers(@PathVariable Long id, @RequestBody Map<String, List<String>> body) {
        List<String> empIds = body.containsKey("empIds") ? body.get("empIds") : body.get("userIds");
        service.bindUsers(id, required(empIds, "empIds"));
        return R.ok();
    }

    /** 覆盖式绑定必须显式带清单：缺字段时拒绝，避免一次误调用把角色下的权限/人员全部清空 */
    private static <T> List<T> required(List<T> list, String field) {
        if (list == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, field + " 必填");
        }
        return list;
    }

    @GetMapping("/roles/{id}/users")
    public R<List<String>> usersOfRole(@PathVariable Long id) {
        return R.ok(service.usersOfRole(id));
    }

    // ───────── 权限点 ─────────
    @GetMapping("/permissions")
    public R<List<Permission>> permissions() {
        return R.ok(service.permissions());
    }

    @PostMapping("/permissions")
    @SaCheckPermission("sys:perm:manage")
    public R<Permission> createPermission(@RequestBody Permission p) {
        return R.ok(service.createPermission(p));
    }

    @PutMapping("/permissions/{id}")
    @SaCheckPermission("sys:perm:manage")
    public R<Permission> updatePermission(@PathVariable Long id, @RequestBody Permission p) {
        p.setId(id);
        return R.ok(service.updatePermission(p));
    }

    @DeleteMapping("/permissions/{id}")
    @SaCheckPermission("sys:perm:manage")
    public R<Void> deletePermission(@PathVariable Long id) {
        service.deletePermission(id);
        return R.ok();
    }

    // ───────── 字典 ─────────
    @GetMapping("/dicts")
    public R<List<DictType>> dictTypes() {
        return R.ok(service.dictTypes());
    }

    @PostMapping("/dicts")
    @SaCheckPermission("sys:dict:manage")
    public R<DictType> createDictType(@RequestBody DictType t) {
        return R.ok(service.createDictType(t));
    }

    @GetMapping("/dicts/{typeCode}/items")
    public R<List<DictItem>> dictItems(@PathVariable String typeCode) {
        return R.ok(service.dictItems(typeCode));
    }

    @PutMapping("/dicts/{typeCode}/items")
    @SaCheckPermission("sys:dict:manage")
    public R<Void> saveDictItems(@PathVariable String typeCode, @RequestBody List<DictItem> items) {
        service.saveDictItems(typeCode, items);
        return R.ok();
    }

    // ───────── 登录日志 ─────────
    @GetMapping("/login-logs")
    @SaCheckPermission("sys:log:query")
    public R<List<LoginLog>> loginLogs(@RequestParam(required = false) String loginName,
                                       @RequestParam(required = false) Boolean success,
                                       @RequestParam(defaultValue = "100") int limit) {
        return R.ok(service.loginLogs(loginName, success, limit));
    }
}
