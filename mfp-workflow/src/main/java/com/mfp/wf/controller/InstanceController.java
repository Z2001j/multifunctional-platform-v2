package com.mfp.wf.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.PageResult;
import com.mfp.common.R;
import com.mfp.common.web.Audit;
import com.mfp.wf.service.WorkflowEngine;
import com.mfp.wf.entity.ProcessDefinition;
import com.mfp.wf.entity.ProcessInstance;
import com.mfp.wf.mapper.ProcessDefinitionMapper;
import com.mfp.wf.service.InstanceQueryService;
import com.mfp.wf.service.WorkflowEngine;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 流程实例（FR-WF-04 手动发起 / FR-RUN）
 */
@RestController
@RequestMapping("/api/web/wf/instances")
@RequiredArgsConstructor
public class InstanceController {

    private final WorkflowEngine engine;
    private final ProcessDefinitionMapper definitionMapper;
    private final InstanceQueryService queryService;

    @Data
    public static class StartReq {
        private String procKey;
        private String title;
        private Map<String, Object> formData;
    }

    /** 手动发起（FR-WF-04）：按已发布定义创建实例 */
    @PostMapping
    @Audit(module = "流程管理", action = "发起流程", key = "req.procKey")
    public R<ProcessInstance> start(@RequestBody StartReq req) {
        String operator = StpUtil.getLoginIdAsString();
        if (req.getProcKey() == null || req.getTitle() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "procKey 与 title 必填");
        }
        ProcessDefinition def = definitionMapper.selectOne(new LambdaQueryWrapper<ProcessDefinition>()
                .eq(ProcessDefinition::getProcKey, req.getProcKey())
                .eq(ProcessDefinition::getStatus, "PUBLISHED")
                .orderByDesc(ProcessDefinition::getVersion)
                .last("LIMIT 1"));
        if (def == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "流程不存在或未发布: " + req.getProcKey());
        }
        if ("SURVEY_INTERNAL".equals(def.getProcKey())) {
            throw new BizException(ErrorCode.A_NO_PERMISSION, "问卷流程由问卷发送创建");
        }
        return R.ok(engine.startInstance(def, def.getBizType(), null, req.getTitle(),
                req.getFormData(), operator, null));
    }

    /** 全量实例（管理员视角，FR-WF 实例监控）：含他人流程单，必须有流程实例菜单权限 */
    @GetMapping("/all")
    @SaCheckPermission("menu:wf-instance")
    public R<PageResult<ProcessInstance>> all(@RequestParam(required = false) String title,
                                              @RequestParam(required = false) String status,
                                              @RequestParam(required = false) String bizType,
                                              @RequestParam(defaultValue = "1") int pageNum,
                                              @RequestParam(defaultValue = "20") int pageSize) {
        return R.ok(queryService.allInstances(title, status, bizType, pageNum, pageSize));
    }

    /** 我发起的（待办中心页签）：只返回当前登录人发起的实例 */
    @GetMapping("/initiated")
    public R<PageResult<ProcessInstance>> initiated(@RequestParam(defaultValue = "1") int pageNum,
                                                    @RequestParam(defaultValue = "20") int pageSize) {
        return R.ok(queryService.initiated(StpUtil.getLoginIdAsString(), pageNum, pageSize));
    }

    /** 实例详情（流程级+字段级权限服务端裁剪，FR-WF-12） */
    @GetMapping("/{id}")
    public R<Map<String, Object>> detail(@PathVariable String id) {
        return R.ok(queryService.instanceDetail(id, StpUtil.getLoginIdAsString()));
    }

    @PostMapping("/{id}/terminate")
    @Audit(module = "流程管理", action = "撤单", key = "id")
    public R<Void> terminate(@PathVariable String id, @RequestBody Map<String, String> body) {
        engine.terminate(id, StpUtil.getLoginIdAsString(), body.get("reason"));
        return R.ok();
    }

    @PostMapping("/{id}/urge")
    @Audit(module = "流程管理", action = "催办", key = "id")
    public R<Integer> urge(@PathVariable String id) {
        return R.ok(engine.urge(id, StpUtil.getLoginIdAsString()));
    }

    @PostMapping("/{id}/recall")
    @Audit(module = "流程管理", action = "撤回", key = "id")
    public R<Void> recall(@PathVariable String id) {
        engine.recall(id, StpUtil.getLoginIdAsString());
        return R.ok();
    }
}
