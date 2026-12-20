package com.mfp.msg.service;

import com.mfp.common.BizException;
import com.mfp.msg.entity.MessageReceiver;
import com.mfp.msg.mapper.MessageMapper;
import com.mfp.msg.mapper.MessageReceiverMapper;
import com.mfp.msg.mapper.SendLogMapper;
import com.mfp.msg.mapper.TemplateMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 站内信状态流转单测（FR-MSG-02）：未读计数、已读权限校验、批量已读。
 */
@ExtendWith(MockitoExtension.class)
class InboxStateFlowTest {

    @Mock private TemplateMapper templateMapper;
    @Mock private MessageMapper messageMapper;
    @Mock private MessageReceiverMapper receiverMapper;
    @Mock private SendLogMapper sendLogMapper;
    @InjectMocks private MessageService service;

    private MessageReceiver receiver(String empId, boolean read) {
        MessageReceiver r = new MessageReceiver();
        r.setId(1L);
        r.setEmpId(empId);
        r.setReadFlag(read);
        r.setMessageId(100L);
        return r;
    }

    @Test
    void unreadCount_delegatesToMapper() {
        when(receiverMapper.selectCount(any())).thenReturn(3L);
        assertEquals(3L, service.unreadCount("E1"));
    }

    @Test
    void markRead_missingReceiver_rejected() {
        when(receiverMapper.selectById(1L)).thenReturn(null);
        assertThrows(BizException.class, () -> service.markRead(1L, "E1"));
    }

    @Test
    void markRead_otherUsersMessage_rejected() {
        when(receiverMapper.selectById(1L)).thenReturn(receiver("E2", false));
        BizException e = assertThrows(BizException.class, () -> service.markRead(1L, "E1"));
        assertTrue(e.getMessage().contains("消息不存在"));
        verify(receiverMapper, never()).updateById(any(MessageReceiver.class));
    }

    @Test
    void markRead_owner_success() {
        MessageReceiver r = receiver("E1", false);
        when(receiverMapper.selectById(1L)).thenReturn(r);
        service.markRead(1L, "E1");
        assertTrue(Boolean.TRUE.equals(r.getReadFlag()));
        assertNotNull(r.getReadAt());
        verify(receiverMapper).updateById(r);
    }

    @Test
    void markAllRead_onlyUnreadUpdated() {
        MessageReceiver r1 = receiver("E1", false);
        MessageReceiver r2 = new MessageReceiver();
        r2.setId(2L); r2.setEmpId("E1"); r2.setReadFlag(false); r2.setMessageId(101L);
        when(receiverMapper.selectList(any())).thenReturn(List.of(r1, r2));

        service.markAllRead("E1");

        assertTrue(Boolean.TRUE.equals(r1.getReadFlag()));
        assertTrue(Boolean.TRUE.equals(r2.getReadFlag()));
        verify(receiverMapper, times(2)).updateById(any(MessageReceiver.class));
    }

    @Test
    void markAllRead_noUnread_noUpdate() {
        when(receiverMapper.selectList(any())).thenReturn(List.of());
        service.markAllRead("E1");
        verify(receiverMapper, never()).updateById(any(MessageReceiver.class));
    }
}
