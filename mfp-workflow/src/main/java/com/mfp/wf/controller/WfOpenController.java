package com.mfp.wf.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.R;
import com.mfp.wf.entity.ProcessDefinition;
import com.mfp.wf.entity.ProcessInstance;
import com.mfp.wf.entity.Task;
import com.mfp.wf.mapper.ProcessDefinitionMapper;
import com.mfp.wf.mapper.ProcessInstanceMapper;
import com.mfp.wf.mapper.TaskMapper;
import com.mfp.wf.service.WorkflowEngine;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 流程域开放接口（未来业务模块对接，FR-WF-03；离职处理联动）
 */
@RestController
@RequestMapping("/api/open/wf")
@RequiredArgsConstructor
public class WfOpenController {

    private final WorkflowEngine engine;
    private final ProcessDefinitionMapper definitionMapper;
    private final ProcessInstanceMapper instanceMapper;
    private final TaskMapper taskMapper;

    /** 业务侧创建流程实例（FR-WF-03 预留对接） */
    @PostMapping("/instances")
    public R<Map<String, Object>> createInstance(@RequestBody Map<String, Object> body) {
        String procKey = String.valueOf(body.get("definitionKey"));
        String bizType = String.valueOf(body.getOrDefault("bizType", "MANUAL"));
        String bizId = String.valueOf(body.getOrDefault("bizId", ""));
        String title = String.valueOf(body.getOrDefault("title", procKey));
        String initiator = String.valueOf(body.get("initiatorId"));
        @SuppressWarnings("unchecked")
        Map<String, Object> formData = (Map<String, Object>) body.get("formData");
        if (procKey.isBlank() || initiator.isBlank()) {
            throw new BizException(ErrorCode.PARAM_ERROR, "definitionKey/initiatorId 必填");
        }
        ProcessDefinition def = definitionMapper.selectOne(new LambdaQueryWrapper<ProcessDefinition>()
                .eq(ProcessDefinition::getProcKey, procKey)
                .eq(ProcessDefinition::getStatus, "PUBLISHED")
                .orderByDesc(ProcessDefinition::getVersion)
                .last("LIMIT 1"));
        if (def == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "流程不存在或未发布: " + procKey);
        }
        ProcessInstance pi = engine.startInstance(def, bizType, bizId, title, formData, initiator, null);
        return R.ok(Map.of("instanceId", pi.getId(), "status", pi.getStatus()));
    }

    @GetMapping("/instances/{id}/status")
    public R<Map<String, Object>> status(@PathVariable String id) {
        ProcessInstance pi = instanceMapper.selectById(id);
        if (pi == null) throw new BizException(ErrorCode.NOT_FOUND, "流程实例不存在");
        return R.ok(Map.of("instanceId", pi.getId(), "status", pi.getStatus(),
                "currentNode", pi.getCurrentNode() == null ? "" : pi.getCurrentNode(),
                "completedAt", pi.getCompletedAt() == null ? "" : pi.getCompletedAt().toString()));
    }

    @GetMapping("/todo-count")
    public R<Long> todoCount(@RequestParam String empId) {
        return R.ok(taskMapper.selectCount(new LambdaQueryWrapper<Task>()
                .eq(Task::getAssigneeId, empId).eq(Task::getStatus, "PENDING")));
    }

    @GetMapping("/pending-tasks")
    public R<List<Task>> pendingTasks(@RequestParam String empId) {
        return R.ok(taskMapper.selectList(new LambdaQueryWrapper<Task>()
                .eq(Task::getAssigneeId, empId).eq(Task::getStatus, "PENDING")));
    }

    @PostMapping("/tasks/reassign")
    public R<Integer> reassignTasks(@RequestBody Map<String, String> body) {
        return R.ok(engine.reassignAll(body.get("fromEmpId"), body.get("toEmpId")));
    }

    @PostMapping("/instances/terminate-by-initiator")
    public R<Integer> terminateByInitiator(@RequestBody Map<String, String> body) {
        return R.ok(engine.terminateAllByInitiator(body.get("initiatorId"),
                body.getOrDefault("reason", "离职终止")));
    }

    /**
     * 本月概览统计（工作台 month_stat 组件）
     *
     * 口径：以「本月我发起」为基准，三个数字满足 initiated = completed + running + 其它状态（如撤单）。
     * 不按 completed_at 统计办结，避免「上月起、本月办结」被计入导致三个数对不上。
     */
    @GetMapping("/stats/month")
    public R<Map<String, Long>> monthStats(@RequestParam String empId) {
        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();

        long initiated = instanceMapper.selectCount(new LambdaQueryWrapper<ProcessInstance>()
                .eq(ProcessInstance::getInitiatorId, empId)
                .ge(ProcessInstance::getCreatedAt, monthStart));
        long completed = instanceMapper.selectCount(new LambdaQueryWrapper<ProcessInstance>()
                .eq(ProcessInstance::getInitiatorId, empId)
                .eq(ProcessInstance::getStatus, "COMPLETED")
                .ge(ProcessInstance::getCreatedAt, monthStart));
        long running = instanceMapper.selectCount(new LambdaQueryWrapper<ProcessInstance>()
                .eq(ProcessInstance::getInitiatorId, empId)
                .eq(ProcessInstance::getStatus, "RUNNING")
                .ge(ProcessInstance::getCreatedAt, monthStart));

        Map<String, Long> stats = new java.util.LinkedHashMap<>();
        stats.put("initiated", initiated);
        stats.put("completed", completed);
        stats.put("running", running);
        return R.ok(stats);
    }
}
