package com.mfp.wf.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.PageResult;
import com.mfp.common.R;
import com.mfp.common.web.Audit;
import com.mfp.wf.entity.MetaBinding;
import com.mfp.wf.entity.MetaSyncLog;
import com.mfp.wf.entity.ProcessDefinition;
import com.mfp.wf.mapper.MetaBindingMapper;
import com.mfp.wf.mapper.MetaSyncLogMapper;
import com.mfp.wf.service.DefinitionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 流程定义管理（FR-WF-01/02）+ 元数据绑定（FR-WF-07）
 */
@RestController
@RequestMapping("/api/web/wf/definitions")
@RequiredArgsConstructor
public class DefinitionController {

    private final DefinitionService definitionService;
    private final MetaBindingMapper bindingMapper;
    private final MetaSyncLogMapper syncLogMapper;

    @GetMapping
    public R<PageResult<ProcessDefinition>> page(@RequestParam(required = false) String name,
                                                 @RequestParam(required = false) String procKey,
                                                 @RequestParam(required = false) String status,
                                                 @RequestParam(required = false) String bizType,
                                                 @RequestParam(defaultValue = "1") int pageNum,
                                                 @RequestParam(defaultValue = "20") int pageSize) {
        return R.ok(definitionService.page(name, procKey, status, bizType, pageNum, pageSize));
    }

    @PostMapping
    @SaCheckPermission("wf:def:create")
    @Audit(module = "流程管理", action = "新建流程定义", key = "def.procKey")
    public R<ProcessDefinition> create(@RequestBody ProcessDefinition def) {
        return R.ok(definitionService.create(def));
    }

    @GetMapping("/{id}")
    public R<ProcessDefinition> detail(@PathVariable Long id) {
        return R.ok(definitionService.detail(id));
    }

    @PutMapping("/{id}")
    @SaCheckPermission("wf:def:create")
    @Audit(module = "流程管理", action = "保存流程草稿", key = "id")
    public R<ProcessDefinition> saveDraft(@PathVariable Long id, @RequestBody ProcessDefinition def) {
        return R.ok(definitionService.saveDraft(id, def));
    }

    @PostMapping("/{id}/publish")
    @SaCheckPermission("wf:def:publish")
    @Audit(module = "流程管理", action = "发布流程", key = "id")
    public R<ProcessDefinition> publish(@PathVariable Long id) {
        return R.ok(definitionService.publish(id, operator()));
    }

    /** 绑定/升级表单版本（固定版本；表单发布新版本后可选择升级或不升级） */
    @PutMapping("/{id}/form")
    @SaCheckPermission("wf:form:manage")
    @Audit(module = "流程管理", action = "绑定表单版本", key = "id")
    public R<ProcessDefinition> bindForm(@PathVariable Long id, @RequestBody Map<String, Long> body) {
        return R.ok(definitionService.bindForm(id, body == null ? null : body.get("formId")));
    }

    @PostMapping("/{id}/offline")
    @SaCheckPermission("wf:def:offline")
    @Audit(module = "流程管理", action = "下线流程", key = "id")
    public R<ProcessDefinition> offline(@PathVariable Long id) {
        return R.ok(definitionService.offline(id, operator()));
    }

    @GetMapping("/{id}/versions")
    public R<List<ProcessDefinition>> versions(@PathVariable Long id) {
        ProcessDefinition d = definitionService.detail(id);
        return R.ok(definitionService.versions(d.getProcKey()));
    }

    @PostMapping("/{id}/copy")
    @SaCheckPermission("wf:def:create")
    @Audit(module = "流程管理", action = "复制流程定义", key = "id")
    public R<ProcessDefinition> copy(@PathVariable Long id) {
        return R.ok(definitionService.copy(id, operator()));
    }

    /** 定义校验（不落库）：画布【校验】与发布前置检查共用 */
    @PostMapping("/validate")
    public R<List<Map<String, Object>>> validate(@RequestBody Map<String, String> body) {
        return R.ok(definitionService.validate(body.get("content")));
    }

    // ───────────── 元数据绑定（FR-WF-07） ─────────────
    @GetMapping("/{id}/bindings")
    public R<List<MetaBinding>> bindings(@PathVariable Long id) {
        return R.ok(bindingMapper.selectList(new LambdaQueryWrapper<MetaBinding>()
                .eq(MetaBinding::getDefinitionId, id)));
    }

    @PutMapping("/{id}/bindings")
    @SaCheckPermission("wf:def:publish")
    @Audit(module = "流程管理", action = "保存元数据绑定", key = "id")
    public R<List<MetaBinding>> saveBindings(@PathVariable Long id, @RequestBody List<MetaBinding> bindings) {
        bindingMapper.delete(new LambdaQueryWrapper<MetaBinding>().eq(MetaBinding::getDefinitionId, id));
        for (MetaBinding b : bindings) {
            b.setId(null);
            b.setDefinitionId(id);
            if (b.getStatus() == null) b.setStatus("ENABLED");
            if (b.getSyncMode() == null) b.setSyncMode("ON_APPROVE");
            bindingMapper.insert(b);
        }
        return R.ok(bindingMapper.selectList(new LambdaQueryWrapper<MetaBinding>()
                .eq(MetaBinding::getDefinitionId, id)));
    }

    @GetMapping("/{id}/sync-logs")
    public R<List<MetaSyncLog>> syncLogs(@PathVariable Long id) {
        List<ProcessDefinition> versions = definitionService.versions(
                definitionService.detail(id).getProcKey());
        List<Long> ids = versions.stream().map(ProcessDefinition::getId).toList();
        List<MetaSyncLog> logs = syncLogMapper.selectList(new LambdaQueryWrapper<MetaSyncLog>()
                .in(MetaSyncLog::getBindingId,
                        bindingMapper.selectList(new LambdaQueryWrapper<MetaBinding>()
                                        .in(MetaBinding::getDefinitionId, ids.isEmpty() ? List.of(-1L) : ids))
                                .stream().map(MetaBinding::getId).toList())
                .orderByDesc(MetaSyncLog::getId).last("LIMIT 100"));
        return R.ok(logs);
    }

    private String operator() {
        try {
            return cn.dev33.satoken.stp.StpUtil.getLoginIdAsString();
        } catch (Exception e) {
            throw new BizException(ErrorCode.A_NOT_LOGIN);
        }
    }
}
