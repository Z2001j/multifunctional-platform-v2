package com.mfp.portal.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mfp.api.feign.WfClient;
import com.mfp.common.json.JsonUtil;
import com.mfp.portal.entity.Component;
import com.mfp.portal.entity.Layout;
import com.mfp.portal.entity.Template;
import com.mfp.portal.mapper.ComponentMapper;
import com.mfp.portal.mapper.LayoutMapper;
import com.mfp.portal.mapper.TemplateMapper;
import cn.dev33.satoken.stp.StpUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 门户服务（FR-HOME）：布局读写（无布局按角色模板初始化）、组件市场、组件数据源聚合
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PortalService {

    private final ComponentMapper componentMapper;
    private final LayoutMapper layoutMapper;
    private final TemplateMapper templateMapper;
    private final WfClient wfClient;

    public List<Component> components() {
        return componentMapper.selectList(new LambdaQueryWrapper<Component>()
                .eq(Component::getStatus, "ENABLED").orderByAsc(Component::getId));
    }

    public List<Template> templates(String scope) {
        LambdaQueryWrapper<Template> qw = new LambdaQueryWrapper<Template>()
                .eq(Template::getStatus, "ENABLED");
        if (scope != null && !scope.isBlank()) qw.eq(Template::getScope, scope);
        return templateMapper.selectList(qw);
    }

    /** 当前用户布局：无则按「角色默认模板」初始化（FR-HOME-04） */
    public Layout getLayout(String empId, String slot) {
        String s = slot == null || slot.isBlank() ? "DEFAULT" : slot;
        Layout layout = layoutMapper.selectOne(new LambdaQueryWrapper<Layout>()
                .eq(Layout::getEmpId, empId).eq(Layout::getSlot, s));
        if (layout != null) return layout;

        // 角色模板匹配
        String layoutJson = null;
        Long templateId = null;
        try {
            List<String> roles = StpUtil.getRoleList(empId);
            for (String role : roles) {
                Template t = templateMapper.selectOne(new LambdaQueryWrapper<Template>()
                        .eq(Template::getScope, "ROLE")
                        .eq(Template::getScopeValue, role)
                        .eq(Template::getStatus, "ENABLED")
                        .last("LIMIT 1"));
                if (t != null) {
                    layoutJson = t.getLayoutJson();
                    templateId = t.getId();
                    break;
                }
            }
            if (layoutJson == null) {
                Template t = templateMapper.selectOne(new LambdaQueryWrapper<Template>()
                        .eq(Template::getScope, "FUNCTION")
                        .eq(Template::getStatus, "ENABLED")
                        .last("LIMIT 1"));
                if (t != null) {
                    layoutJson = t.getLayoutJson();
                    templateId = t.getId();
                }
            }
        } catch (Exception e) {
            log.warn("角色模板匹配失败: {}", e.getMessage());
        }
        if (layoutJson == null) {
            layoutJson = "{\"cols\":12,\"widgets\":[{\"code\":\"my_todo\",\"w\":6},{\"code\":\"month_stat\",\"w\":3},{\"code\":\"quick_links\",\"w\":3}]}";
        }
        Layout created = new Layout();
        created.setEmpId(empId);
        created.setSlot(s);
        created.setLayoutJson(layoutJson);
        created.setIsCurrent(true);
        created.setUpdatedAt(LocalDateTime.now());
        layoutMapper.insert(created);
        log.info("用户 {} 布局已按模板初始化（templateId={}）", empId, templateId);
        return created;
    }

    /** 保存个人布局（FR-HOME-02） */
    public Layout saveLayout(String empId, String slot, String layoutJson) {
        String s = slot == null || slot.isBlank() ? "DEFAULT" : slot;
        Layout layout = layoutMapper.selectOne(new LambdaQueryWrapper<Layout>()
                .eq(Layout::getEmpId, empId).eq(Layout::getSlot, s));
        if (layout == null) {
            layout = new Layout();
            layout.setEmpId(empId);
            layout.setSlot(s);
        }
        layout.setLayoutJson(layoutJson);
        layout.setIsCurrent(true);
        layout.setUpdatedAt(LocalDateTime.now());
        if (layout.getId() == null) {
            layoutMapper.insert(layout);
        } else {
            layoutMapper.updateById(layout);
        }
        return layout;
    }

    /** 应用默认模板（FR-HOME-03） */
    public Layout applyTemplate(String empId, Long templateId, String slot) {
        Template t = templateMapper.selectById(templateId);
        if (t == null) {
            throw new com.mfp.common.BizException(com.mfp.common.ErrorCode.P_TEMPLATE_NOT_FOUND);
        }
        return saveLayout(empId, slot, t.getLayoutJson());
    }

    /** 组件数据源统一出口（FR-HOME 组件渲染） */
    public Map<String, Object> widgetData(String code, String empId) {
        Map<String, Object> data = new LinkedHashMap<>();
        switch (code) {
            case "my_todo" -> {
                try {
                    var resp = wfClient.todoCount(empId);
                    data.put("count", resp.isSuccess() && resp.getData() != null ? resp.getData() : 0);
                } catch (Exception e) {
                    data.put("count", 0);
                }
            }
            case "month_stat" -> {
                // 本月我发起的流程状态分布（V1.0 此处硬编码 0，属缺陷）
                Map<String, Long> stats = null;
                try {
                    var resp = wfClient.monthStats(empId);
                    if (resp != null && resp.isSuccess()) {
                        stats = resp.getData();
                    }
                } catch (Exception e) {
                    log.warn("查询本月流程统计失败（workflow 不可用？）：{}", e.getMessage());
                }
                if (stats == null) {
                    stats = Map.of("initiated", 0L, "completed", 0L, "running", 0L);
                }
                data.put("initiated", stats.getOrDefault("initiated", 0L));
                data.put("completed", stats.getOrDefault("completed", 0L));
                data.put("running", stats.getOrDefault("running", 0L));
            }
            case "quick_links" -> data.put("links", List.of(
                    Map.of("code", "start_flow", "name", "发起流程"),
                    Map.of("code", "contacts", "name", "通讯录"),
                    Map.of("code", "survey", "name", "问卷"),
                    Map.of("code", "message", "name", "消息")));
            case "notice" -> data.put("items", List.of(
                    Map.of("title", "平台 V1.0 上线安排", "date", "2026-11-20"),
                    Map.of("title", "年度信息安全培训通知", "date", "2026-11-26")));
            default -> data.put("items", List.of());
        }
        return data;
    }
}
