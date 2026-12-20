package com.mfp.auth.controller;

import com.mfp.auth.service.SysAdminService;
import com.mfp.common.BizException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 角色绑定入参契约单测：分配用户按 empIds 接收（兼容历史的 userIds），避免字段名不一致时静默写入空列表。
 */
@ExtendWith(MockitoExtension.class)
class SysControllerTest {

    @Mock private SysAdminService service;

    @InjectMocks private SysController controller;

    @Test
    void 分配用户_按empIds接收() {
        controller.bindUsers(2L, Map.of("empIds", List.of("10000000003")));

        verify(service).bindUsers(2L, List.of("10000000003"));
    }

    @Test
    void 分配用户_旧字段userIds也接收() {
        controller.bindUsers(2L, Map.of("userIds", List.of("10000000003")));

        verify(service).bindUsers(2L, List.of("10000000003"));
    }

    @Test
    void 分配用户_两个字段同时出现_empIds优先() {
        controller.bindUsers(2L, Map.of("empIds", List.of("1"), "userIds", List.of("2")));

        verify(service).bindUsers(2L, List.of("1"));
    }

    @Test
    void 分配用户_未带字段_拒绝而不是清空() {
        BizException ex = assertThrows(BizException.class, () -> controller.bindUsers(2L, Map.of()));

        assertEquals(90001, ex.getCode());
        verify(service, never()).bindUsers(anyLong(), any());
    }

    @Test
    void 绑定权限_未带permIds_拒绝而不是清空() {
        BizException ex = assertThrows(BizException.class, () -> controller.bindPermissions(2L, Map.of()));

        assertEquals(90001, ex.getCode());
        verify(service, never()).bindPermissions(anyLong(), any());
    }

    @Test
    void 绑定权限_按permIds接收() {
        controller.bindPermissions(2L, Map.of("permIds", List.of(1L, 2L)));

        verify(service).bindPermissions(2L, List.of(1L, 2L));
    }
}
