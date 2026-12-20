package com.mfp.auth.kafka;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.mfp.api.event.OrgEvent;
import com.mfp.auth.LambdaCacheBootstrap;
import com.mfp.auth.entity.Account;
import com.mfp.auth.mapper.AccountMapper;
import com.mfp.common.json.JsonUtil;
import cn.dev33.satoken.stp.StpUtil;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 组织事件消费单测（FR-AUTH-06/07）：换号改登录名并踢出会话、离职停用、撤销离职启用。
 * 所有写入都只更新各自的列，不整行回写。
 */
@ExtendWith(MockitoExtension.class)
class OrgEventListenerTest {

    @Mock private AccountMapper accountMapper;
    @InjectMocks private OrgEventListener listener;

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @BeforeAll
    static void initEntityMeta() {
        LambdaCacheBootstrap.init(Account.class);
    }

    private void existingAccount(boolean pwdChanged) {
        Account account = new Account();
        account.setId(3L);
        account.setEmpId("10000000003");
        account.setLoginName("h00000003");
        account.setPasswordHash(encoder.encode("old-pass-1"));
        account.setPwdChanged(pwdChanged);
        account.setStatus("ACTIVE");
        account.setFailCount(0);
        when(accountMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(account);
    }

    @Test
    void numberChanged_updatesLoginNameAndKicksOut_keepsCustomPassword() {
        existingAccount(true);
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            listener.onOrgEvent(event(OrgEvent.EMP_NO_CHANGED, Map.of("newShortNo", "h90000102")));
            stp.verify(() -> StpUtil.kickout("10000000003"));
        }
        String sqlSet = capturedUpdate();
        assertTrue(sqlSet.contains("login_name"), sqlSet);
        // 已改过初始密码：不能被重置
        assertFalse(sqlSet.contains("password_hash"), sqlSet);
        assertTrue(capturedUpdateWrapper().getParamNameValuePairs().containsValue("h90000102"));
        verify(accountMapper, never()).updateById(any(Account.class));
    }

    @Test
    void numberChanged_defaultPasswordNotChanged_resetsToNewShortNo() {
        existingAccount(false);

        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            listener.onOrgEvent(event(OrgEvent.EMP_NO_CHANGED, Map.of("newShortNo", "h90000102")));
        }

        assertTrue(capturedUpdate().contains("password_hash"));
        String hash = capturedUpdateWrapper().getParamNameValuePairs().values().stream()
                .filter(String.class::isInstance).map(String.class::cast)
                .filter(v -> v.startsWith("$2")).findFirst().orElse("");
        assertTrue(encoder.matches("h90000102!", hash), "初始密码应重置为 新短工号 + !");
    }

    @Test
    void numberChanged_blankShortNo_noWriteButStillKicksOut() {
        existingAccount(true);
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            listener.onOrgEvent(event(OrgEvent.EMP_NO_CHANGED, Map.of("reason", "无新工号")));
            stp.verify(() -> StpUtil.kickout("10000000003"));
        }
        verify(accountMapper, never()).update(any(), any());
    }

    @Test
    void resigned_disablesAccountAndLogsOut() {
        existingAccount(true);
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            listener.onOrgEvent(event(OrgEvent.EMP_RESIGNED, Map.of("taskPolicy", "TRANSFER")));
            stp.verify(() -> StpUtil.logout("10000000003"));
        }
        assertTrue(capturedUpdate().contains("status"));
        assertTrue(capturedUpdateWrapper().getParamNameValuePairs().containsValue("DISABLED"));
        assertFalse(capturedUpdate().contains("login_name"));
    }

    @Test
    void resignCancelled_reenablesAccount() {
        existingAccount(true);
        listener.onOrgEvent(event(OrgEvent.EMP_RESIGN_CANCELLED, Map.of()));

        assertTrue(capturedUpdateWrapper().getParamNameValuePairs().containsValue("ACTIVE"));
    }

    @Test
    void resigned_accountMissing_noWrite() {
        when(accountMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            listener.onOrgEvent(event(OrgEvent.EMP_RESIGNED, Map.of()));
        }
        verify(accountMapper, never()).update(any(), any());
    }

    @Test
    void created_accountAlreadyExists_skipsInsert() {
        when(accountMapper.selectCount(any())).thenReturn(1L);

        listener.onOrgEvent(event(OrgEvent.EMP_CREATED, Map.of("shortNo", "h90000102")));

        verify(accountMapper, never()).insert(any(Account.class));
    }

    @Test
    void created_noAccount_createsWithDefaultPassword() {
        when(accountMapper.selectCount(any())).thenReturn(0L);

        listener.onOrgEvent(event(OrgEvent.EMP_CREATED, Map.of("shortNo", "h90000102")));

        ArgumentCaptor<Account> saved = ArgumentCaptor.forClass(Account.class);
        verify(accountMapper).insert(saved.capture());
        assertEquals("h90000102", saved.getValue().getLoginName());
        assertEquals("10000000003", saved.getValue().getEmpId());
        assertTrue(encoder.matches("h90000102!", saved.getValue().getPasswordHash()));
        assertEquals(Boolean.FALSE, saved.getValue().getPwdChanged());
    }

    private String event(String type, Map<String, Object> payload) {
        return JsonUtil.toJson(new OrgEvent(type, "10000000003", JsonUtil.toJson(payload)));
    }

    private String capturedUpdate() {
        return capturedUpdateWrapper().getSqlSet();
    }

    @SuppressWarnings("unchecked")
    private LambdaUpdateWrapper<Account> capturedUpdateWrapper() {
        ArgumentCaptor<LambdaUpdateWrapper<Account>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(accountMapper).update(isNull(), captor.capture());
        return captor.getValue();
    }
}
