package com.mfp.portal.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.mfp.common.R;
import com.mfp.portal.entity.Component;
import com.mfp.portal.entity.Layout;
import com.mfp.portal.entity.Template;
import com.mfp.portal.service.PortalService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 首页自定义（FR-HOME）
 */
@RestController
@RequestMapping("/api/web/portal")
@RequiredArgsConstructor
public class PortalController {

    private final PortalService portalService;

    @Data
    public static class SaveLayoutReq {
        private String slot;
        private String layoutJson;
        private Long templateId;
    }

    @GetMapping("/components")
    public R<List<Component>> components() {
        return R.ok(portalService.components());
    }

    @GetMapping("/layout")
    public R<Layout> layout(@RequestParam(defaultValue = "DEFAULT") String slot) {
        return R.ok(portalService.getLayout(StpUtil.getLoginIdAsString(), slot));
    }

    @PutMapping("/layout")
    public R<Layout> save(@RequestBody SaveLayoutReq req) {
        return R.ok(portalService.saveLayout(StpUtil.getLoginIdAsString(), req.getSlot(), req.getLayoutJson()));
    }

    @GetMapping("/templates")
    public R<List<Template>> templates(@RequestParam(required = false) String scope) {
        return R.ok(portalService.templates(scope));
    }

    @PostMapping("/layout/apply-template")
    public R<Layout> applyTemplate(@RequestBody SaveLayoutReq req) {
        return R.ok(portalService.applyTemplate(StpUtil.getLoginIdAsString(),
                req.getTemplateId(), req.getSlot()));
    }

    /** 组件数据源统一出口 */
    @GetMapping("/widget-data")
    public R<Map<String, Object>> widgetData(@RequestParam String code) {
        return R.ok(portalService.widgetData(code, StpUtil.getLoginIdAsString()));
    }
}
