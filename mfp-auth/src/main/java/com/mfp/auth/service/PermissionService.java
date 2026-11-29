package com.mfp.auth.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mfp.auth.dto.MeResp.MenuNode;
import com.mfp.auth.entity.Permission;
import com.mfp.auth.entity.RolePermission;
import com.mfp.auth.entity.UserRole;
import com.mfp.auth.mapper.PermissionMapper;
import com.mfp.auth.mapper.RoleMapper;
import com.mfp.auth.mapper.RolePermissionMapper;
import com.mfp.auth.mapper.UserRoleMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 权限查询：角色码/权限码/菜单树
 */
@Service
@RequiredArgsConstructor
public class PermissionService {

    private final UserRoleMapper userRoleMapper;
    private final RoleMapper roleMapper;
    private final RolePermissionMapper rolePermissionMapper;
    private final PermissionMapper permissionMapper;

    public List<String> loadRoleCodes(String empId) {
        List<UserRole> urs = userRoleMapper.selectList(new LambdaQueryWrapper<UserRole>().eq(UserRole::getEmpId, empId));
        if (urs.isEmpty()) {
            return List.of();
        }
        Set<Long> roleIds = urs.stream().map(UserRole::getRoleId).collect(Collectors.toSet());
        return roleMapper.selectBatchIds(roleIds).stream()
                .filter(r -> "ENABLED".equals(r.getStatus()))
                .map(r -> r.getCode())
                .toList();
    }

    public List<String> loadPermissionCodes(String empId) {
        List<UserRole> urs = userRoleMapper.selectList(new LambdaQueryWrapper<UserRole>().eq(UserRole::getEmpId, empId));
        if (urs.isEmpty()) {
            return List.of();
        }
        Set<Long> roleIds = urs.stream().map(UserRole::getRoleId).collect(Collectors.toSet());
        List<RolePermission> rps = rolePermissionMapper.selectList(
                new LambdaQueryWrapper<RolePermission>().in(RolePermission::getRoleId, roleIds));
        if (rps.isEmpty()) {
            return List.of();
        }
        Set<Long> permIds = rps.stream().map(RolePermission::getPermissionId).collect(Collectors.toSet());
        return permissionMapper.selectBatchIds(permIds).stream()
                .filter(p -> "ENABLED".equals(p.getStatus()))
                .map(Permission::getCode)
                .distinct()
                .toList();
    }

    /** 用户的菜单树（仅 MENU 类型，按权限过滤） */
    public List<MenuNode> menuTree(String empId) {
        List<UserRole> urs = userRoleMapper.selectList(new LambdaQueryWrapper<UserRole>().eq(UserRole::getEmpId, empId));
        if (urs.isEmpty()) {
            return List.of();
        }
        Set<Long> roleIds = urs.stream().map(UserRole::getRoleId).collect(Collectors.toSet());
        Set<Long> permIds = rolePermissionMapper.selectList(
                        new LambdaQueryWrapper<RolePermission>().in(RolePermission::getRoleId, roleIds))
                .stream().map(RolePermission::getPermissionId).collect(Collectors.toSet());
        List<Permission> menus = permissionMapper.selectBatchIds(permIds).stream()
                .filter(p -> "MENU".equals(p.getType()) && "ENABLED".equals(p.getStatus()))
                .toList();
        return buildTree(menus, 0L);
    }

    private List<MenuNode> buildTree(List<Permission> all, Long parentId) {
        return all.stream()
                .filter(p -> parentId.equals(p.getParentId()))
                .sorted(Comparator.comparingInt(Permission::getSortNo))
                .map(p -> MenuNode.builder()
                        .id(p.getId())
                        .code(p.getCode())
                        .name(p.getName())
                        .path(p.getPath())
                        .sortNo(p.getSortNo())
                        .children(buildTree(all, p.getId()))
                        .build())
                .toList();
    }
}
