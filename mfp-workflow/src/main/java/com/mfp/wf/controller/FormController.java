package com.mfp.wf.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.mfp.common.R;
import com.mfp.common.web.Audit;
import com.mfp.wf.entity.FormDefinition;
import com.mfp.wf.service.FormService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 表单定义管理（FR-WF-06）
 */
@RestController
@RequestMapping("/api/web/wf/forms")
@RequiredArgsConstructor
public class FormController {

    private final FormService formService;

    @GetMapping
    public R<List<FormDefinition>> list() {
        return R.ok(formService.list());
    }

    @PostMapping
    @Audit(module = "流程管理", action = "新建表单模板", key = "form.formKey")
    public R<FormDefinition> create(@RequestBody FormDefinition form) {
        return R.ok(formService.create(form));
    }

    @GetMapping("/{id}")
    public R<FormDefinition> detail(@PathVariable Long id) {
        return R.ok(formService.detail(id));
    }

    @PutMapping("/{id}")
    @Audit(module = "流程管理", action = "保存表单模板", key = "id")
    public R<FormDefinition> save(@PathVariable Long id, @RequestBody FormDefinition form) {
        return R.ok(formService.save(id, form));
    }

    @PostMapping("/{id}/publish")
    @Audit(module = "流程管理", action = "发布表单模板", key = "id")
    public R<FormDefinition> publish(@PathVariable Long id) {
        return R.ok(formService.publish(id, operator()));
    }

    private String operator() {
        try {
            return cn.dev33.satoken.stp.StpUtil.getLoginIdAsString();
        } catch (Exception e) {
            return "system";
        }
    }
}
