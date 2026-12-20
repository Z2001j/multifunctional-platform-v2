package com.mfp.msg.service;

import com.mfp.msg.entity.Template;
import com.mfp.msg.mapper.MessageMapper;
import com.mfp.msg.mapper.MessageReceiverMapper;
import com.mfp.msg.mapper.SendLogMapper;
import com.mfp.msg.mapper.TemplateMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 消息模板渲染与发送单测（FR-MSG-01）：${var} 替换、缺模板/缺接收人静默跳过、收件人去重。
 */
@ExtendWith(MockitoExtension.class)
class TemplateRenderTest {

    @Mock private TemplateMapper templateMapper;
    @Mock private MessageMapper messageMapper;
    @Mock private MessageReceiverMapper receiverMapper;
    @Mock private SendLogMapper sendLogMapper;
    @InjectMocks private MessageService service;

    @Test
    void render_nullContent_returnsEmpty() {
        assertEquals("", service.render(null, Map.of()));
    }

    @Test
    void render_replacesVariables() {
        Map<String, Object> ctx = Map.of("name", "张三", "amount", 8000);
        assertEquals("张三提交了一笔 8000 元的采购申请",
                service.render("${name}提交了一笔 ${amount} 元的采购申请", ctx));
    }

    @Test
    void render_missingVariable_returnsEmptyString() {
        assertEquals("您好 ，请知悉", service.render("您好 ${who}，请知悉", Map.of()));
    }

    @Test
    void render_nullContext_allVariablesEmpty() {
        assertEquals("待办：", service.render("待办：${node}", null));
    }

    @Test
    void render_specialChars_notBroken() {
        assertEquals("金额 $100 已确认",
                service.render("金额 ${v} 已确认", Map.of("v", "$100")));
    }

    @Test
    void sendByTemplate_missingTemplate_skip() {
        when(templateMapper.selectOne(any())).thenReturn(null);
        service.sendByTemplate("NOT_EXIST", Map.of("empId", "E1"));
        verify(messageMapper, never()).insert(any(com.mfp.msg.entity.Message.class));
    }

    @Test
    void sendByTemplate_missingReceiver_skip() {
        when(templateMapper.selectOne(any())).thenReturn(new Template());
        service.sendByTemplate("TODO", Map.of("title", "待办"));
        verify(messageMapper, never()).insert(any(com.mfp.msg.entity.Message.class));
    }

    @Test
    void sendByTemplate_success_rendersAndCreatesReceivers() {
        Template tpl = new Template();
        tpl.setCode("TODO");
        tpl.setName("待办：${node}");
        tpl.setContent("您有新的 ${node} 待处理");
        when(templateMapper.selectOne(any())).thenReturn(tpl);

        Map<String, Object> ctx = new LinkedHashMap<>();
        ctx.put("empId", "E1");
        ctx.put("node", "财务审批");
        ctx.put("instanceId", "I1");
        service.sendByTemplate("TODO", ctx);

        ArgumentCaptor<com.mfp.msg.entity.Message> msg = ArgumentCaptor.forClass(com.mfp.msg.entity.Message.class);
        verify(messageMapper).insert(msg.capture());
        assertEquals("待办：财务审批", msg.getValue().getTitle());
        assertEquals("您有新的 财务审批 待处理", msg.getValue().getContent());
        assertEquals("I1", msg.getValue().getBizType());
        verify(receiverMapper).insert(any(com.mfp.msg.entity.MessageReceiver.class));
        verify(sendLogMapper).insert(any(com.mfp.msg.entity.SendLog.class));
    }
}
