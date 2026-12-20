package com.mfp.auth.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.mfp.auth.entity.LoginLog;
import com.mfp.auth.LambdaCacheBootstrap;
import com.mfp.auth.entity.Account;
import com.mfp.auth.mapper.AccountMapper;
import com.mfp.auth.mapper.LoginLogMapper;
import com.mfp.api.feign.OrgClient;
import com.mfp.common.BizException;
import org.junit.jupiter.api.BeforeAll;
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
 * 登录锁定策略单测（FR-AUTH-01/03）：连续失败 5 次锁定 30 分钟，成功后清零；
 * 登录只回写审计列，不能整行回写（否则会把并发的「换工号改登录名」覆盖回去）；登录日志一次登录只记一条。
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

    @BeforeAll
    static void initEntityMeta() {
        LambdaCacheBootstrap.init(Account.class);
    }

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
        verify(accountMapper, never()).update(any(), any());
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
        assertTrue(capturedLoginUpdate().contains("fail_count"));
    }

    /** 登录成功：只允许回写审计列（失败次数/锁定/最近登录），登录名与密码Hash必须不在 UPDATE 列里 */
    @Test
    void login_success_writesOnlyAuditColumns_neverLoginName() {
        account.setLoginName("h90000101");
        when(accountMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(account);
        when(permissionService.loadPermissionCodes(any())).thenReturn(java.util.List.of("emp:view"));
        when(permissionService.loadRoleCodes(any())).thenReturn(java.util.List.of("STAFF"));

        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getTokenValue).thenReturn("test-token");
            stp.when(StpUtil::getSession).thenReturn(mock(cn.dev33.satoken.session.SaSession.class));
            authService.login("h90000101", "a00000001!", "127.0.0.1");
        }

        String sqlSet = capturedLoginUpdate();
        assertTrue(sqlSet.contains("last_login_at"), sqlSet);
        assertFalse(sqlSet.contains("login_name"), "整行回写会把并发的换号结果覆盖回去：" + sqlSet);
        assertFalse(sqlSet.contains("password_hash"), sqlSet);
        verify(accountMapper, never()).updateById(any(Account.class));
    }

    @Test
    void login_success_logsExactlyOneSuccessEntry() {
        when(accountMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(account);
        when(permissionService.loadPermissionCodes(any())).thenReturn(java.util.List.of());
        when(permissionService.loadRoleCodes(any())).thenReturn(java.util.List.of());
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getTokenValue).thenReturn("test-token");
            stp.when(StpUtil::getSession).thenReturn(mock(cn.dev33.satoken.session.SaSession.class));
            authService.login("a00000001", "a00000001!", "127.0.0.1");
        }
        // 以前每次成功登录都会先多记一条「账号不存在或已失效」的失败日志
        ArgumentCaptor<LoginLog> log = ArgumentCaptor.forClass(LoginLog.class);
        verify(loginLogMapper, times(1)).insert(log.capture());
        assertEquals(Boolean.TRUE, log.getValue().getSuccess());
        assertNull(log.getValue().getMessage());
    }

    @Test
    void login_unknownAccount_logsExactlyOneFailureEntry() {
        when(accountMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);
        assertThrows(BizException.class, () -> authService.login("nobody", "whatever", "127.0.0.1"));
        ArgumentCaptor<LoginLog> log = ArgumentCaptor.forClass(LoginLog.class);
        verify(loginLogMapper, times(1)).insert(log.capture());
        assertEquals(Boolean.FALSE, log.getValue().getSuccess());
    }

    @SuppressWarnings("unchecked")
    private String capturedLoginUpdate() {
        ArgumentCaptor<LambdaUpdateWrapper<Account>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(accountMapper).update(isNull(), captor.capture());
        return captor.getValue().getSqlSet();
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
