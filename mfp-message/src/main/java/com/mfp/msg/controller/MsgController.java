package com.mfp.msg.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.mfp.common.PageResult;
import com.mfp.common.R;
import com.mfp.common.web.AuditPublisher;
import com.mfp.common.web.AuditEvent;
import com.mfp.msg.entity.OperationLog;
import com.mfp.msg.entity.Template;
import com.mfp.msg.mapper.OperationLogMapper;
import com.mfp.msg.service.MessageService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 消息中心（FR-MSG）+ 模板管理（FR-SYS-05）+ 操作日志查询（FR-SYS-06）
 */
@RestController
@RequiredArgsConstructor
public class MsgController {

    private final MessageService messageService;
    private final OperationLogMapper operationLogMapper;

    @GetMapping("/api/web/msg/messages")
    public R<PageResult<Map<String, Object>>> messages(@RequestParam(required = false) Boolean unreadOnly,
                                                       @RequestParam(defaultValue = "1") int pageNum,
                                                       @RequestParam(defaultValue = "20") int pageSize) {
        return R.ok(messageService.inbox(StpUtil.getLoginIdAsString(), unreadOnly, pageNum, pageSize));
    }

    @GetMapping("/api/web/msg/unread-count")
    public R<Long> unreadCount() {
        return R.ok(messageService.unreadCount(StpUtil.getLoginIdAsString()));
    }

    @PutMapping("/api/web/msg/{receiverId}/read")
    public R<Void> read(@PathVariable Long receiverId) {
        messageService.markRead(receiverId, StpUtil.getLoginIdAsString());
        return R.ok();
    }

    @PutMapping("/api/web/msg/read-all")
    public R<Void> readAll() {
        messageService.markAllRead(StpUtil.getLoginIdAsString());
        return R.ok();
    }

    // ───────── 模板管理 ─────────
    @GetMapping("/api/web/msg/templates")
    public R<List<Template>> templates() {
        return R.ok(messageService.templates());
    }

    @PostMapping("/api/web/msg/templates")
    @SaCheckPermission("sys:template:manage")
    public R<Template> saveTemplate(@RequestBody Template t) {
        return R.ok(messageService.saveTemplate(t));
    }

    /** 业务侧按模板发站内信（开放接口） */
    @PostMapping("/api/open/msg/send")
    public R<Void> openSend(@RequestBody Map<String, Object> body) {
        String template = String.valueOf(body.get("template"));
        @SuppressWarnings("unchecked")
        Map<String, Object> context = (Map<String, Object>) body.get("context");
        messageService.sendByTemplate(template, context);
        return R.ok();
    }

    // ───────── 操作日志（FR-SYS-06） ─────────
    @GetMapping("/api/web/msg/operation-logs")
    @SaCheckPermission("sys:log:query")
    public R<List<OperationLog>> operationLogs(@RequestParam(required = false) String module,
                                               @RequestParam(required = false) String empId,
                                               @RequestParam(defaultValue = "100") int limit) {
        return R.ok(operationLogMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<OperationLog>()
                        .eq(module != null && !module.isBlank(), OperationLog::getModule, module)
                        .eq(empId != null && !empId.isBlank(), OperationLog::getEmpId, empId)
                        .orderByDesc(OperationLog::getId)
                        .last("LIMIT " + Math.min(Math.max(limit, 1), 500))));
    }
}
