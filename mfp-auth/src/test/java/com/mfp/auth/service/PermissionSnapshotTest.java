package com.mfp.auth.service;

import com.mfp.auth.entity.Permission;
import com.mfp.auth.entity.Role;
import com.mfp.auth.entity.RolePermission;
import com.mfp.auth.entity.UserRole;
import com.mfp.auth.mapper.PermissionMapper;
import com.mfp.auth.mapper.RoleMapper;
import com.mfp.auth.mapper.RolePermissionMapper;
import com.mfp.auth.mapper.UserRoleMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 权限快照单测（FR-AUTH-04）：角色/权限仅 ENABLED 生效，菜单树按 sortNo 且只含 MENU。
 */
@ExtendWith(MockitoExtension.class)
class PermissionSnapshotTest {

    @Mock private UserRoleMapper userRoleMapper;
    @Mock private RoleMapper roleMapper;
    @Mock private RolePermissionMapper rolePermissionMapper;
    @Mock private PermissionMapper permissionMapper;
    @InjectMocks private PermissionService service;

    private UserRole ur(long roleId) {
        UserRole u = new UserRole();
        u.setEmpId("E1");
        u.setRoleId(roleId);
        return u;
    }

    private Role role(long id, String code, String status) {
        Role r = new Role();
        r.setId(id);
        r.setCode(code);
        r.setStatus(status);
        return r;
    }

    private Permission perm(long id, Long parent, String type, String code, String status, int sort) {
        Permission p = new Permission();
        p.setId(id);
        p.setParentId(parent);
        p.setType(type);
        p.setCode(code);
        p.setStatus(status);
        p.setSortNo(sort);
        p.setName(code);
        return p;
    }

    @Test
    void noRoles_returnsEmpty() {
        when(userRoleMapper.selectList(any())).thenReturn(List.of());
        assertTrue(service.loadRoleCodes("E1").isEmpty());
        assertTrue(service.loadPermissionCodes("E1").isEmpty());
        assertTrue(service.menuTree("E1").isEmpty());
        verify(roleMapper, never()).selectBatchIds(any());
    }

    @Test
    void loadRoleCodes_filtersDisabled() {
        when(userRoleMapper.selectList(any())).thenReturn(List.of(ur(1L), ur(2L)));
        when(roleMapper.selectBatchIds(any())).thenReturn(List.of(
                role(1L, "ADMIN", "ENABLED"), role(2L, "GUEST", "DISABLED")));
        assertEquals(List.of("ADMIN"), service.loadRoleCodes("E1"));
    }

    @Test
    void loadPermissionCodes_dedup_and_filterDisabled() {
        when(userRoleMapper.selectList(any())).thenReturn(List.of(ur(1L), ur(2L)));
        RolePermission rp1 = new RolePermission();
        rp1.setRoleId(1L); rp1.setPermissionId(10L);
        RolePermission rp2 = new RolePermission();
        rp2.setRoleId(2L); rp2.setPermissionId(10L);
        when(rolePermissionMapper.selectList(any())).thenReturn(List.of(rp1, rp2));
        when(permissionMapper.selectBatchIds(any())).thenReturn(List.of(
                perm(10L, 0L, "ACTION", "emp:view", "ENABLED", 1),
                perm(11L, 0L, "ACTION", "emp:del", "DISABLED", 2)));
        assertEquals(List.of("emp:view"), service.loadPermissionCodes("E1"));
    }

    @Test
    void menuTree_onlyEnabledMenus_sortedAndNested() {
        when(userRoleMapper.selectList(any())).thenReturn(List.of(ur(1L)));
        RolePermission rp = new RolePermission();
        rp.setRoleId(1L); rp.setPermissionId(100L);
        when(rolePermissionMapper.selectList(any())).thenReturn(List.of(rp));
        when(permissionMapper.selectBatchIds(any())).thenReturn(List.of(
                perm(20L, 10L, "MENU", "menu:child", "ENABLED", 1),
                perm(10L, 0L, "MENU", "menu:parent", "ENABLED", 2),
                perm(30L, 0L, "ACTION", "menu:hidden", "ENABLED", 0),
                perm(21L, 10L, "MENU", "menu:disabled", "DISABLED", 0)));

        var tree = service.menuTree("E1");
        assertEquals(1, tree.size());
        assertEquals("menu:parent", tree.get(0).getCode());
        assertEquals(1, tree.get(0).getChildren().size());
        assertEquals("menu:child", tree.get(0).getChildren().get(0).getCode());
    }
}
