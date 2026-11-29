package com.mfp.auth.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mfp.auth.config.StpInterfaceImpl;
import com.mfp.auth.entity.*;
import com.mfp.auth.mapper.*;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.web.Audit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 系统管理（FR-SYS）：角色/权限/字典 的增删改查与绑定
 */
@Service
@RequiredArgsConstructor
public class SysAdminService {

    private final RoleMapper roleMapper;
    private final PermissionMapper permissionMapper;
    private final RolePermissionMapper rolePermissionMapper;
    private final UserRoleMapper userRoleMapper;
    private final DictTypeMapper dictTypeMapper;
    private final DictItemMapper dictItemMapper;
    private final LoginLogMapper loginLogMapper;
    private final PermissionService permissionService;

    // ───────────── 角色 ─────────────
    public List<Role> roles() {
        return roleMapper.selectList(null);
    }

    @Audit(module = "系统管理", action = "新增角色")
    @Transactional
    public Role createRole(Role role) {
        role.setId(null);
        if (role.getStatus() == null) role.setStatus("ENABLED");
        roleMapper.insert(role);
        return role;
    }

    @Audit(module = "系统管理", action = "修改角色", key = "role.id")
    @Transactional
    public Role updateRole(Role role) {
        Role old = roleMapper.selectById(role.getId());
        if (old == null) throw new BizException(ErrorCode.NOT_FOUND, "角色不存在");
        old.setName(role.getName());
        old.setRemark(role.getRemark());
        old.setStatus(role.getStatus());
        roleMapper.updateById(old);
        // 角色权限变更后，已登录用户会话中的权限快照在下次登录/被踢出后生效；此处主动刷新当前在线会话
        refreshSessionsOfRole(role.getId());
        return old;
    }

    @Audit(module = "系统管理", action = "删除角色", key = "id")
    @Transactional
    public void deleteRole(Long id) {
        if (!userRoleMapper.selectList(new LambdaQueryWrapper<UserRole>().eq(UserRole::getRoleId, id)).isEmpty()) {
            throw new BizException(ErrorCode.S_ROLE_IN_USE);
        }
        roleMapper.deleteById(id);
        rolePermissionMapper.delete(new LambdaQueryWrapper<RolePermission>().eq(RolePermission::getRoleId, id));
    }

    /** 角色绑定权限（覆盖式） */
    @Audit(module = "系统管理", action = "角色绑定权限", key = "roleId")
    @Transactional
    public void bindPermissions(Long roleId, List<Long> permIds) {
        rolePermissionMapper.delete(new LambdaQueryWrapper<RolePermission>().eq(RolePermission::getRoleId, roleId));
        for (Long pid : permIds) {
            RolePermission rp = new RolePermission();
            rp.setRoleId(roleId);
            rp.setPermissionId(pid);
            rolePermissionMapper.insert(rp);
        }
        refreshSessionsOfRole(roleId);
    }

    public List<Long> permissionsOfRole(Long roleId) {
        return rolePermissionMapper.selectList(new LambdaQueryWrapper<RolePermission>().eq(RolePermission::getRoleId, roleId))
                .stream().map(RolePermission::getPermissionId).toList();
    }

    /** 角色绑定用户（覆盖式） */
    @Audit(module = "系统管理", action = "角色分配用户", key = "roleId")
    @Transactional
    public void bindUsers(Long roleId, List<String> empIds) {
        userRoleMapper.delete(new LambdaQueryWrapper<UserRole>().eq(UserRole::getRoleId, roleId));
        for (String empId : empIds) {
            UserRole ur = new UserRole();
            ur.setEmpId(empId);
            ur.setRoleId(roleId);
            userRoleMapper.insert(ur);
        }
        refreshSessionsOfRole(roleId);
    }

    public List<String> usersOfRole(Long roleId) {
        return userRoleMapper.selectList(new LambdaQueryWrapper<UserRole>().eq(UserRole::getRoleId, roleId))
                .stream().map(UserRole::getEmpId).toList();
    }

    /** 刷新持有该角色用户在线会话的权限快照（保持权限即时生效） */
    private void refreshSessionsOfRole(Long roleId) {
        for (String empId : usersOfRole(roleId)) {
            try {
                var session = StpUtil.getSessionByLoginId(empId, false);
                if (session != null) {
                    session.set(StpInterfaceImpl.KEY_PERMS, permissionService.loadPermissionCodes(empId));
                    session.set(StpInterfaceImpl.KEY_ROLES, permissionService.loadRoleCodes(empId));
                }
            } catch (Exception ignored) {
                // 用户不在线
            }
        }
    }

    // ───────────── 权限点 ─────────────
    public List<Permission> permissions() {
        return permissionMapper.selectList(null);
    }

    @Audit(module = "系统管理", action = "新增权限点")
    @Transactional
    public Permission createPermission(Permission p) {
        p.setId(null);
        permissionMapper.insert(p);
        return p;
    }

    @Audit(module = "系统管理", action = "修改权限点", key = "p.id")
    @Transactional
    public Permission updatePermission(Permission p) {
        Permission old = permissionMapper.selectById(p.getId());
        if (old == null) throw new BizException(ErrorCode.NOT_FOUND, "权限点不存在");
        old.setName(p.getName());
        old.setCode(p.getCode());
        old.setPath(p.getPath());
        old.setSortNo(p.getSortNo());
        old.setStatus(p.getStatus());
        old.setType(p.getType());
        old.setParentId(p.getParentId());
        permissionMapper.updateById(old);
        return old;
    }

    @Audit(module = "系统管理", action = "删除权限点", key = "id")
    @Transactional
    public void deletePermission(Long id) {
        permissionMapper.deleteById(id);
        rolePermissionMapper.delete(new LambdaQueryWrapper<RolePermission>().eq(RolePermission::getPermissionId, id));
    }

    // ───────────── 字典 ─────────────
    public List<DictType> dictTypes() {
        return dictTypeMapper.selectList(null);
    }

    public List<DictItem> dictItems(String typeCode) {
        return dictItemMapper.selectList(new LambdaQueryWrapper<DictItem>()
                .eq(DictItem::getTypeCode, typeCode).orderByAsc(DictItem::getSortNo));
    }

    @Audit(module = "系统管理", action = "新增字典类型")
    @Transactional
    public DictType createDictType(DictType t) {
        t.setId(null);
        dictTypeMapper.insert(t);
        return t;
    }

    @Audit(module = "系统管理", action = "保存字典项", key = "typeCode")
    @Transactional
    public void saveDictItems(String typeCode, List<DictItem> items) {
        dictItemMapper.delete(new LambdaQueryWrapper<DictItem>().eq(DictItem::getTypeCode, typeCode));
        for (DictItem item : items) {
            item.setId(null);
            item.setTypeCode(typeCode);
            dictItemMapper.insert(item);
        }
    }

    // ───────────── 登录日志 ─────────────
    public List<LoginLog> loginLogs(String loginName, Boolean success, int limit) {
        LambdaQueryWrapper<LoginLog> qw = new LambdaQueryWrapper<LoginLog>()
                .orderByDesc(LoginLog::getId);
        if (loginName != null && !loginName.isBlank()) {
            qw.eq(LoginLog::getLoginName, loginName);
        }
        if (success != null) {
            qw.eq(LoginLog::getSuccess, success);
        }
        qw.last("LIMIT " + Math.min(Math.max(limit, 1), 500));
        return loginLogMapper.selectList(qw);
    }
}
