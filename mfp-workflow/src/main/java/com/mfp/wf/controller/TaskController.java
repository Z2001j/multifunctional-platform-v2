package com.mfp.wf.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.mfp.common.PageResult;
import com.mfp.common.R;
import com.mfp.common.web.Audit;
import com.mfp.wf.entity.ProcessInstance;
import com.mfp.wf.entity.Task;
import com.mfp.wf.service.InstanceQueryService;
import com.mfp.wf.service.SurveyService;
import com.mfp.wf.service.WorkflowEngine;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 待办中心（FR-RUN）与任务处理
 */
@RestController
@RequestMapping("/api/web/wf/tasks")
@RequiredArgsConstructor
public class TaskController {

    private final InstanceQueryService queryService;
    private final WorkflowEngine engine;
    private final SurveyService surveyService;

    @GetMapping("/todo")
    public R<PageResult<Task>> todo(@RequestParam(defaultValue = "1") int pageNum,
                                    @RequestParam(defaultValue = "20") int pageSize) {
        return R.ok(queryService.todo(StpUtil.getLoginIdAsString(), pageNum, pageSize));
    }

    @GetMapping("/done")
    public R<PageResult<Task>> done(@RequestParam(defaultValue = "1") int pageNum,
                                    @RequestParam(defaultValue = "20") int pageSize) {
        return R.ok(queryService.done(StpUtil.getLoginIdAsString(), pageNum, pageSize));
    }

    @GetMapping("/cc")
    public R<PageResult<ProcessInstance>> cc(@RequestParam(defaultValue = "1") int pageNum,
                                             @RequestParam(defaultValue = "20") int pageSize) {
        return R.ok(queryService.cc(StpUtil.getLoginIdAsString(), pageNum, pageSize));
    }

    /** 任务处理页数据：表单 schema+已裁剪数据+可用按钮+轨迹（FR-RUN-05） */
    @GetMapping("/{taskId}")
    public R<Map<String, Object>> detail(@PathVariable String taskId) {
        return R.ok(queryService.taskDetail(taskId, StpUtil.getLoginIdAsString()));
    }

    @Data
    public static class CompleteReq {
        /** AGREE / REJECT / TRANSFER */
        private String action;
        private String opinion;
        private Map<String, Object> formData;
        private String targetNodeId;
        private String transferTo;
    }

    /** 处理任务（按钮权限与字段编辑权限均由服务端校验/过滤，FR-WF-11/12） */
    @PostMapping("/{taskId}/complete")
    @Audit(module = "流程管理", action = "任务处理", key = "taskId")
    public R<Task> complete(@PathVariable String taskId, @RequestBody CompleteReq req) {
        return R.ok(engine.completeTask(taskId, req.getAction(), req.getOpinion(),
                req.getFormData(), req.getTargetNodeId(), req.getTransferTo(),
                StpUtil.getLoginIdAsString()));
    }

    @PostMapping("/{taskId}/save")
    public R<Void> saveDraft(@PathVariable String taskId,
                             @RequestBody Map<String, Object> formData) {
        engine.saveDraft(taskId, formData, StpUtil.getLoginIdAsString());
        return R.ok();
    }

    /** 问卷提交（FR-WF-05） */
    @PostMapping("/{taskId}/survey-submit")
    public R<Void> surveySubmit(@PathVariable String taskId,
                                @RequestBody Map<String, Object> formData) {
        surveyService.submitSurvey(taskId, formData, StpUtil.getLoginIdAsString());
        return R.ok();
    }
}
