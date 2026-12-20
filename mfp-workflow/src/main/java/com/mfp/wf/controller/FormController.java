package com.mfp.wf.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.mfp.common.R;
import com.mfp.common.web.Audit;
import com.mfp.wf.entity.FormDefinition;
import com.mfp.wf.service.FormService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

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

    /** 表单总览：按 formKey 聚合（版本、状态、被哪些流程引用） */
    @GetMapping("/overview")
    public R<List<Map<String, Object>>> overview() {
        return R.ok(formService.overview());
    }

    /** 某个 formKey 的全部版本 */
    @GetMapping("/versions")
    public R<List<FormDefinition>> versions(@RequestParam String formKey) {
        return R.ok(formService.versions(formKey));
    }

    /** 基于指定版本新建草稿版本 */
    @PostMapping("/{id}/copy")
    @SaCheckPermission("wf:form:manage")
    @Audit(module = "流程管理", action = "复制表单版本", key = "id")
    public R<FormDefinition> copy(@PathVariable Long id) {
        return R.ok(formService.copyVersion(id));
    }

    @PostMapping
    @SaCheckPermission("wf:form:manage")
    @Audit(module = "流程管理", action = "新建表单模板", key = "form.formKey")
    public R<FormDefinition> create(@RequestBody FormDefinition form) {
        return R.ok(formService.create(form));
    }

    @GetMapping("/{id}")
    public R<FormDefinition> detail(@PathVariable Long id) {
        return R.ok(formService.detail(id));
    }

    @PutMapping("/{id}")
    @SaCheckPermission("wf:form:manage")
    @Audit(module = "流程管理", action = "保存表单模板", key = "id")
    public R<FormDefinition> save(@PathVariable Long id, @RequestBody FormDefinition form) {
        return R.ok(formService.save(id, form));
    }

    /** 删除单个表单版本（被引用时拒绝） */
    @DeleteMapping("/{id}")
    @SaCheckPermission("wf:form:manage")
    @Audit(module = "流程管理", action = "删除表单版本", key = "id")
    public R<Void> delete(@PathVariable Long id) {
        formService.delete(id);
        return R.ok();
    }

    /** 删除整个表单（同一 formKey 的所有版本，任一被引用则整体拒绝） */
    @DeleteMapping
    @SaCheckPermission("wf:form:manage")
    @Audit(module = "流程管理", action = "删除表单", key = "formKey")
    public R<Void> deleteGroup(@RequestParam String formKey) {
        formService.deleteGroup(formKey);
        return R.ok();
    }

    @PostMapping("/{id}/publish")
    @SaCheckPermission("wf:form:manage")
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
