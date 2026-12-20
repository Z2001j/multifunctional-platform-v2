package com.mfp.auth.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mfp.auth.entity.Account;
import com.mfp.auth.mapper.AccountMapper;
import com.mfp.auth.mapper.LoginLogMapper;
import com.mfp.api.feign.OrgClient;
import com.mfp.common.BizException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 登录锁定策略单测（FR-AUTH-01/03）：连续失败 5 次锁定 30 分钟，成功后清零。
 * 纯单测：不起 Spring 容器，仅 Mockito 模拟 Mapper 与静态 Sa-Token。
 */
@ExtendWith(MockitoExtension.class)
class AuthLoginLockTest {

    @Mock private AccountMapper accountMapper;
    @Mock private LoginLogMapper loginLogMapper;
    @Mock private PermissionService permissionService;
    @Mock private OrgClient orgClient;
    @InjectMocks private AuthService authService;

    private Account account;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @BeforeEach
    void setUp() {
        account = new Account();
        account.setId(1L);
        account.setEmpId("10000000001");
        account.setLoginName("a00000001");
        account.setPasswordHash(encoder.encode("a00000001!"));
        account.setStatus("ACTIVE");
        account.setFailCount(0);
        account.setPwdChanged(false);
    }

    @Test
    void login_unknownAccount_wrongPassword() {
        when(accountMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);
        BizException e = assertThrows(BizException.class,
                () -> authService.login("nobody", "whatever", "127.0.0.1"));
        assertTrue(e.getMessage().contains("账号不存在"));
        verify(accountMapper, never()).updateById(any(Account.class));
    }

    @Test
    void login_disabledAccount_rejected() {
        account.setStatus("DISABLED");
        when(accountMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(account);
        BizException e = assertThrows(BizException.class,
                () -> authService.login("a00000001", "a00000001!", "127.0.0.1"));
        assertTrue(e.getMessage().contains("停用"));
    }

    @Test
    void login_lockedAccount_rejected() {
        account.setLockUntil(LocalDateTime.now().plusMinutes(10));
        when(accountMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(account);
        BizException e = assertThrows(BizException.class,
                () -> authService.login("a00000001", "a00000001!", "127.0.0.1"));
        assertTrue(e.getMessage().contains("锁定"));
    }

    @Test
    void login_wrongPassword_incrementsFailCount() {
        when(accountMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(account);
        BizException e = assertThrows(BizException.class,
                () -> authService.login("a00000001", "wrong", "127.0.0.1"));
        assertTrue(e.getMessage().contains("还可尝试"));
        assertEquals(1, account.getFailCount());
        ArgumentCaptor<Account> captor = ArgumentCaptor.forClass(Account.class);
        verify(accountMapper).updateById(captor.capture());
        assertEquals(1, captor.getValue().getFailCount());
    }

    @Test
    void login_fifthFailure_locksFor30Minutes() {
        account.setFailCount(AuthService.MAX_FAIL - 1);
        when(accountMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(account);
        assertThrows(BizException.class,
                () -> authService.login("a00000001", "wrong", "127.0.0.1"));
        assertNotNull(account.getLockUntil());
        assertTrue(account.getLockUntil().isAfter(LocalDateTime.now().plusMinutes(25)));
        assertTrue(account.getLockUntil().isBefore(LocalDateTime.now().plusMinutes(31)));
        // 锁定时失败计数清零，避免重复累加
        assertEquals(0, account.getFailCount());
    }

    @Test
    void login_success_resetsCounters_andWritesSessionSnapshot() {
        account.setFailCount(3);
        when(accountMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(account);
        when(permissionService.loadPermissionCodes(any())).thenReturn(java.util.List.of("emp:view"));
        when(permissionService.loadRoleCodes(any())).thenReturn(java.util.List.of("ADMIN"));

        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            cn.dev33.satoken.session.SaSession session = mock(cn.dev33.satoken.session.SaSession.class);
            stp.when(StpUtil::getTokenValue).thenReturn("test-token");
            stp.when(StpUtil::getSession).thenReturn(session);
            AuthService.LoginResult result = authService.login("  A00000001 ", "a00000001!", "127.0.0.1");

            assertEquals("test-token", result.token());
            assertTrue(result.needChangePwd());
            assertEquals("10000000001", result.empId());
            assertEquals(0, account.getFailCount());
            assertNull(account.getLockUntil());
            assertEquals("127.0.0.1", account.getLastLoginIp());
            stp.verify(() -> StpUtil.login("10000000001"), times(1));
        }
        verify(permissionService).loadPermissionCodes("10000000001");
        verify(permissionService).loadRoleCodes("10000000001");
    }
}
