package com.mfp.msg.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.PageResult;
import com.mfp.msg.entity.Message;
import com.mfp.msg.entity.MessageReceiver;
import com.mfp.msg.entity.SendLog;
import com.mfp.msg.entity.Template;
import com.mfp.msg.mapper.MessageMapper;
import com.mfp.msg.mapper.MessageReceiverMapper;
import com.mfp.msg.mapper.SendLogMapper;
import com.mfp.msg.mapper.TemplateMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 消息服务（FR-WF-08 / FR-MSG）：模板渲染 → 站内信落库；渠道适配器模式（INBOX 实现，EMAIL/SMS/企微预留）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MessageService {

    private static final Pattern VAR = Pattern.compile("\\$\\{([a-zA-Z0-9_]+)}");

    private final TemplateMapper templateMapper;
    private final MessageMapper messageMapper;
    private final MessageReceiverMapper receiverMapper;
    private final SendLogMapper sendLogMapper;

    /** 模板渲染：${var} 替换 */
    public String render(String content, Map<String, Object> context) {
        if (content == null) return "";
        Matcher m = VAR.matcher(content);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            Object v = context == null ? null : context.get(m.group(1));
            m.appendReplacement(sb, Matcher.quoteReplacement(v == null ? "" : String.valueOf(v)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** 按模板发送站内信（msg-send 事件消费入口 / 开放接口共用） */
    @Transactional
    public void sendByTemplate(String templateCode, Map<String, Object> context) {
        Template tpl = templateMapper.selectOne(new LambdaQueryWrapper<Template>()
                .eq(Template::getCode, templateCode)
                .eq(Template::getStatus, "ENABLED")
                .last("LIMIT 1"));
        if (tpl == null) {
            log.warn("消息模板不存在或已停用: {}", templateCode);
            return;
        }
        Object empId = context == null ? null : context.get("empId");
        if (empId == null || String.valueOf(empId).isBlank()) {
            log.warn("消息缺少接收人: {}", templateCode);
            return;
        }
        String title = render(tpl.getName(), context);
        String content = render(tpl.getContent(), context);
        sendInbox(templateCode, title, content,
                context == null ? null : (String) context.get("instanceId"),
                null, String.valueOf(empId), List.of(String.valueOf(empId)));
    }

    /** 站内信落库（channel 适配器：INBOX 即达；EMAIL/SMS 记录发送日志待重试） */
    @Transactional
    public void sendInbox(String templateCode, String title, String content,
                          String bizType, String bizKey, String senderId, List<String> empIds) {
        Message msg = new Message();
        msg.setTemplateCode(templateCode);
        msg.setTitle(title);
        msg.setContent(content);
        msg.setBizType(bizType);
        msg.setBizKey(bizKey);
        msg.setSenderId(senderId);
        msg.setCreatedAt(LocalDateTime.now());
        messageMapper.insert(msg);

        List<String> targets = empIds != null && !empIds.isEmpty() ? empIds : List.of();
        for (String empId : targets) {
            if (empId == null || empId.isBlank()) continue;
            MessageReceiver r = new MessageReceiver();
            r.setMessageId(msg.getId());
            r.setEmpId(empId);
            r.setReadFlag(false);
            receiverMapper.insert(r);
        }
        SendLog slog = new SendLog();
        slog.setTemplateCode(templateCode);
        slog.setChannel("INBOX");
        slog.setEmpId(targets.isEmpty() ? senderId : targets.get(0));
        slog.setStatus("SENT");
        slog.setRetryCount(0);
        slog.setCreatedAt(LocalDateTime.now());
        sendLogMapper.insert(slog);
    }

    // ────────────── 查询（FR-MSG） ──────────────
    public PageResult<Map<String, Object>> inbox(String empId, Boolean unreadOnly,
                                                 int pageNum, int pageSize) {
        LambdaQueryWrapper<MessageReceiver> qw = new LambdaQueryWrapper<MessageReceiver>()
                .eq(MessageReceiver::getEmpId, empId)
                .orderByDesc(MessageReceiver::getId);
        if (Boolean.TRUE.equals(unreadOnly)) qw.eq(MessageReceiver::getReadFlag, false);
        Page<MessageReceiver> page = receiverMapper.selectPage(new Page<>(pageNum, pageSize), qw);
        List<Map<String, Object>> list = page.getRecords().stream().map(r -> {
            Message msg = messageMapper.selectById(r.getMessageId());
            Map<String, Object> row = Map.of(
                    "receiverId", r.getId(),
                    "read", Boolean.TRUE.equals(r.getReadFlag()),
                    "readAt", r.getReadAt() == null ? "" : r.getReadAt().toString(),
                    "messageId", msg == null ? 0 : msg.getId(),
                    "title", msg == null ? "" : msg.getTitle(),
                    "content", msg == null ? "" : msg.getContent(),
                    "templateCode", msg == null ? "" : msg.getTemplateCode(),
                    "createdAt", msg == null ? "" : msg.getCreatedAt().toString());
            return row;
        }).toList();
        return PageResult.of(page.getTotal(), pageNum, pageSize, list);
    }

    public long unreadCount(String empId) {
        return receiverMapper.selectCount(new LambdaQueryWrapper<MessageReceiver>()
                .eq(MessageReceiver::getEmpId, empId)
                .eq(MessageReceiver::getReadFlag, false));
    }

    public void markRead(Long receiverId, String empId) {
        MessageReceiver r = receiverMapper.selectById(receiverId);
        if (r == null || !r.getEmpId().equals(empId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "消息不存在");
        }
        r.setReadFlag(true);
        r.setReadAt(LocalDateTime.now());
        receiverMapper.updateById(r);
    }

    public void markAllRead(String empId) {
        List<MessageReceiver> unread = receiverMapper.selectList(new LambdaQueryWrapper<MessageReceiver>()
                .eq(MessageReceiver::getEmpId, empId)
                .eq(MessageReceiver::getReadFlag, false));
        for (MessageReceiver r : unread) {
            r.setReadFlag(true);
            r.setReadAt(LocalDateTime.now());
            receiverMapper.updateById(r);
        }
    }

    // ────────────── 模板管理（FR-SYS-05） ──────────────
    public List<Template> templates() {
        return templateMapper.selectList(null);
    }

    @Transactional
    public Template saveTemplate(Template t) {
        if (t.getId() == null) {
            t.setStatus("ENABLED");
            templateMapper.insert(t);
        } else {
            Template old = templateMapper.selectById(t.getId());
            if (old == null) throw new BizException(ErrorCode.NOT_FOUND, "模板不存在");
            old.setName(t.getName());
            old.setChannel(t.getChannel());
            old.setContent(t.getContent());
            old.setStatus(t.getStatus());
            templateMapper.updateById(old);
            return old;
        }
        return t;
    }
}
