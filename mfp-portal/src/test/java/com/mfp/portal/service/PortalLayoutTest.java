package com.mfp.portal.service;

import com.mfp.api.feign.WfClient;
import com.mfp.common.BizException;
import com.mfp.portal.entity.Component;
import com.mfp.portal.entity.Layout;
import com.mfp.portal.entity.Template;
import com.mfp.portal.mapper.ComponentMapper;
import com.mfp.portal.mapper.LayoutMapper;
import com.mfp.portal.mapper.TemplateMapper;
import cn.dev33.satoken.stp.StpUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 门户布局单测（FR-HOME-02/03/04）：默认模板初始化、保存 upsert、应用模板校验。
 */
@ExtendWith(MockitoExtension.class)
class PortalLayoutTest {

    @Mock private ComponentMapper componentMapper;
    @Mock private LayoutMapper layoutMapper;
    @Mock private TemplateMapper templateMapper;
    @Mock private WfClient wfClient;
    @InjectMocks private PortalService service;

    @Test
    void components_onlyEnabled() {
        when(componentMapper.selectList(any())).thenReturn(List.of(new Component()));
        assertEquals(1, service.components().size());
    }

    @Test
    void templates_scopeFilterPassed() {
        when(templateMapper.selectList(any())).thenReturn(List.of(new Template()));
        assertEquals(1, service.templates("ROLE").size());
        assertEquals(1, service.templates(null).size());
    }

    @Test
    void getLayout_existing_returnedWithoutInit() {
        Layout existing = new Layout();
        existing.setLayoutJson("{}");
        when(layoutMapper.selectOne(any())).thenReturn(existing);
        assertSame(existing, service.getLayout("E1", "DEFAULT"));
        verify(layoutMapper, never()).insert(any(Layout.class));
    }

    @Test
    void getLayout_noExisting_usesBuiltinDefault() {
        when(layoutMapper.selectOne(any())).thenReturn(null);
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(() -> StpUtil.getRoleList("E1")).thenReturn(List.of());
            Layout created = service.getLayout("E1", "DEFAULT");
            assertEquals("E1", created.getEmpId());
            assertEquals("DEFAULT", created.getSlot());
            assertTrue(created.getLayoutJson().contains("my_todo"));
            assertTrue(Boolean.TRUE.equals(created.getIsCurrent()));
            verify(layoutMapper).insert(any(Layout.class));
        }
    }

    @Test
    void getLayout_noExisting_matchesRoleTemplate() {
        Template roleTpl = new Template();
        roleTpl.setId(7L);
        roleTpl.setLayoutJson("{\"cols\":12,\"widgets\":[{\"code\":\"notice\"}]}");
        when(layoutMapper.selectOne(any())).thenReturn(null);
        when(templateMapper.selectOne(any())).thenReturn(roleTpl);

        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(() -> StpUtil.getRoleList("E1")).thenReturn(List.of("ADMIN"));
            Layout created = service.getLayout("E1", "DEFAULT");
            assertTrue(created.getLayoutJson().contains("notice"));
        }
    }

    @Test
    void saveLayout_new_inserts() {
        when(layoutMapper.selectOne(any())).thenReturn(null);
        Layout saved = service.saveLayout("E1", "DEFAULT", "{\"a\":1}");
        assertEquals("{\"a\":1}", saved.getLayoutJson());
        verify(layoutMapper).insert(any(Layout.class));
        verify(layoutMapper, never()).updateById(any(Layout.class));
    }

    @Test
    void saveLayout_existing_updates() {
        Layout existing = new Layout();
        existing.setId(9L);
        existing.setEmpId("E1");
        when(layoutMapper.selectOne(any())).thenReturn(existing);
        service.saveLayout("E1", "DEFAULT", "{\"b\":2}");
        assertEquals("{\"b\":2}", existing.getLayoutJson());
        verify(layoutMapper).updateById(existing);
        verify(layoutMapper, never()).insert(any(Layout.class));
    }

    @Test
    void applyTemplate_missing_rejected() {
        when(templateMapper.selectById(99L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.applyTemplate("E1", 99L, "DEFAULT"));
    }

    @Test
    void applyTemplate_existing_savesLayout() {
        Template tpl = new Template();
        tpl.setId(3L);
        tpl.setLayoutJson("{\"widgets\":[]}");
        when(templateMapper.selectById(3L)).thenReturn(tpl);
        when(layoutMapper.selectOne(any())).thenReturn(null);

        Layout result = service.applyTemplate("E1", 3L, "DEFAULT");
        assertEquals("{\"widgets\":[]}", result.getLayoutJson());
    }
}
