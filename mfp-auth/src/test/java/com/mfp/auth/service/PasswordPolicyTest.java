package com.mfp.auth.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.mockito.ArgumentCaptor;
import com.mfp.auth.LambdaCacheBootstrap;
import com.mfp.auth.entity.Account;
import com.mfp.auth.mapper.AccountMapper;
import com.mfp.auth.mapper.LoginLogMapper;
import com.mfp.api.feign.OrgClient;
import com.mfp.common.BizException;
import cn.dev33.satoken.stp.StpUtil;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 密码策略单测（FR-AUTH-02）：至少 8 位且同时包含字母和数字，旧密码校验。
 */
@ExtendWith(MockitoExtension.class)
class PasswordPolicyTest {

    @Mock private AccountMapper accountMapper;
    @Mock private LoginLogMapper loginLogMapper;
    @Mock private PermissionService permissionService;
    @Mock private OrgClient orgClient;
    @InjectMocks private AuthService authService;

    private Account account;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @BeforeAll
    static void initEntityMeta() {
        LambdaCacheBootstrap.init(Account.class);
    }

    @BeforeEach
    void setUp() {
        account = new Account();
        account.setEmpId("10000000001");
        account.setPasswordHash(encoder.encode("oldpass1"));
        account.setPwdChanged(false);
    }

    private void withLogin(Runnable action) {
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getLoginIdAsString).thenReturn("10000000001");
            action.run();
        }
    }

    @Test
    void changePwd_wrongOldPassword_rejected() {
        when(accountMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(account);
        withLogin(() -> {
            BizException e = assertThrows(BizException.class,
                    () -> authService.changePassword("wrongold", "newpass1"));
            assertEquals(10006, e.getCode());
        });
        verify(accountMapper, never()).updateById(any(Account.class));
        verify(accountMapper, never()).update(any(), any());
    }

    @Test
    void changePwd_missingAccount_rejected() {
        when(accountMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);
        withLogin(() -> assertThrows(BizException.class,
                () -> authService.changePassword("oldpass1", "newpass1")));
    }

    @Test
    void changePwd_tooShort_rejected() {
        when(accountMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(account);
        withLogin(() -> {
            BizException e = assertThrows(BizException.class,
                    () -> authService.changePassword("oldpass1", "abc123"));
            assertEquals(10007, e.getCode());
        });
    }

    @Test
    void changePwd_lettersOnly_rejected() {
        when(accountMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(account);
        withLogin(() -> assertThrows(BizException.class,
                () -> authService.changePassword("oldpass1", "passwordonly")));
    }

    @Test
    void changePwd_digitsOnly_rejected() {
        when(accountMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(account);
        withLogin(() -> assertThrows(BizException.class,
                () -> authService.changePassword("oldpass1", "12345678")));
    }

    @Test
    void changePwd_valid_marksChanged() {
        when(accountMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(account);
        withLogin(() -> {
            authService.changePassword("oldpass1", "newpass123");
            assertTrue(Boolean.TRUE.equals(account.getPwdChanged()));
            assertTrue(encoder.matches("newpass123", account.getPasswordHash()));
        });
        // 只回写密码列：整行回写会覆盖并发的换号/登录审计字段
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<Account>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(accountMapper).update(isNull(), captor.capture());
        String sqlSet = captor.getValue().getSqlSet();
        assertTrue(sqlSet.contains("password_hash"), sqlSet);
        assertTrue(sqlSet.contains("pwd_changed"), sqlSet);
        assertFalse(sqlSet.contains("login_name"), sqlSet);
        verify(accountMapper, never()).updateById(any(Account.class));
    }
}
