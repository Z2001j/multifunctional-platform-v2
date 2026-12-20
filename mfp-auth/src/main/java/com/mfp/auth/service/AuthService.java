package com.mfp.auth.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.mfp.api.dto.EmployeeDTO;
import com.mfp.api.feign.OrgClient;
import com.mfp.auth.config.StpInterfaceImpl;
import com.mfp.auth.entity.Account;
import com.mfp.auth.entity.LoginLog;
import com.mfp.auth.mapper.AccountMapper;
import com.mfp.auth.mapper.LoginLogMapper;
import com.mfp.common.BizException;
import com.mfp.common.ErrorCode;
import com.mfp.common.R;
import com.mfp.auth.dto.MeResp;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 登录认证（FR-AUTH）：短工号登录、锁定策略、首登改密、会话写入权限快照
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    public static final int MAX_FAIL = 5;
    public static final int LOCK_MINUTES = 30;

    private final AccountMapper accountMapper;
    private final LoginLogMapper loginLogMapper;
    private final PermissionService permissionService;
    private final OrgClient orgClient;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    /** 登录：成功后写入会话（token/权限/角色），返回 token 与是否需改密 */
    public LoginResult login(String loginName, String password, String ip) {
        Account acc = accountMapper.selectOne(new LambdaQueryWrapper<Account>()
                .eq(Account::getLoginName, loginName.trim().toLowerCase()));
        if (acc == null) {
            logLogin(loginName, null, false, ip, "账号不存在或已失效");
            throw new BizException(ErrorCode.A_PASSWORD_WRONG, "账号不存在或已失效");
        }
        if ("DISABLED".equals(acc.getStatus())) {
            logLogin(loginName, acc, false, ip, "账号已停用");
            throw new BizException(ErrorCode.A_PASSWORD_WRONG, "账号已停用，请联系管理员");
        }
        if ("LOCKED".equals(acc.getStatus()) || (acc.getLockUntil() != null && acc.getLockUntil().isAfter(LocalDateTime.now()))) {
            logLogin(loginName, acc, false, ip, "账号锁定中");
            throw new BizException(ErrorCode.A_ACCOUNT_LOCKED,
                    "失败次数过多，账号已锁定至 " + acc.getLockUntil());
        }
        if (!encoder.matches(password, acc.getPasswordHash())) {
            int fails = (acc.getFailCount() == null ? 0 : acc.getFailCount()) + 1;
            acc.setFailCount(fails);
            acc.setUpdatedAt(LocalDateTime.now());
            if (fails >= MAX_FAIL) {
                acc.setLockUntil(LocalDateTime.now().plusMinutes(LOCK_MINUTES));
                acc.setFailCount(0);
            }
            writeLoginState(acc);
            logLogin(loginName, acc, false, ip, "密码错误");
            throw new BizException(ErrorCode.A_PASSWORD_WRONG,
                    "密码错误，还可尝试 " + (MAX_FAIL - fails) + " 次");
        }

        // 登录成功
        acc.setFailCount(0);
        acc.setLockUntil(null);
        acc.setLastLoginAt(LocalDateTime.now());
        acc.setLastLoginIp(ip);
        acc.setUpdatedAt(LocalDateTime.now());
        writeLoginState(acc);

        StpUtil.login(acc.getEmpId());
        // 权限快照写入共享会话（所有服务经 Redis 读取，避免逐服务查询）
        var perms = permissionService.loadPermissionCodes(acc.getEmpId());
        var roles = permissionService.loadRoleCodes(acc.getEmpId());
        StpUtil.getSession().set(StpInterfaceImpl.KEY_PERMS, perms);
        StpUtil.getSession().set(StpInterfaceImpl.KEY_ROLES, roles);
        logLogin(loginName, acc, true, ip, null);

        return new LoginResult(StpUtil.getTokenValue(), !Boolean.TRUE.equals(acc.getPwdChanged()), acc.getEmpId());
    }

    public record LoginResult(String token, boolean needChangePwd, String empId) {
    }

    /** 当前用户信息 + 菜单权限树 */
    public MeResp me() {
        String empId = StpUtil.getLoginIdAsString();
        Account acc = accountMapper.selectOne(new LambdaQueryWrapper<Account>().eq(Account::getEmpId, empId));
        String name = null, longNo = null, shortNo = null, deptName = null, positionName = null;
        String phone = null, email = null;
        try {
            R<EmployeeDTO> resp = orgClient.getEmployee(empId);
            if (resp.isSuccess() && resp.getData() != null) {
                EmployeeDTO e = resp.getData();
                name = e.getName();
                longNo = e.getLongNo();
                shortNo = e.getShortNo();
                deptName = e.getDeptName();
                positionName = e.getPositionName();
                phone = e.getPhone();
                email = e.getEmail();
            }
        } catch (Exception e) {
            log.warn("查询人员档案失败（org 服务不可用？）：{}", e.getMessage());
        }
        return MeResp.builder()
                .empId(empId)
                .name(name)
                .longNo(longNo)
                .shortNo(shortNo)
                .deptName(deptName)
                .positionName(positionName)
                .phone(phone)
                .email(email)
                .needChangePwd(acc == null || !Boolean.TRUE.equals(acc.getPwdChanged()))
                .roles(permissionService.loadRoleCodes(empId))
                .perms(permissionService.loadPermissionCodes(empId))
                .menus(permissionService.menuTree(empId))
                .build();
    }

    /** 修改密码（FR-AUTH-02）：校验旧密码 + 强度策略，首登改密复用本接口 */
    public void changePassword(String oldPassword, String newPassword) {
        String empId = StpUtil.getLoginIdAsString();
        Account acc = accountMapper.selectOne(new LambdaQueryWrapper<Account>().eq(Account::getEmpId, empId));
        if (acc == null || !encoder.matches(oldPassword, acc.getPasswordHash())) {
            throw new BizException(ErrorCode.A_OLD_PWD_WRONG);
        }
        if (newPassword == null || newPassword.length() < 8
                || !newPassword.matches(".*[a-zA-Z].*") || !newPassword.matches(".*\\d.*")) {
            throw new BizException(ErrorCode.A_PWD_WEAK);
        }
        acc.setPasswordHash(encoder.encode(newPassword));
        acc.setPwdChanged(true);
        acc.setUpdatedAt(LocalDateTime.now());
        accountMapper.update(null, new LambdaUpdateWrapper<Account>()
                .eq(Account::getId, acc.getId())
                .set(Account::getPasswordHash, acc.getPasswordHash())
                .set(Account::getPwdChanged, acc.getPwdChanged())
                .set(Account::getUpdatedAt, acc.getUpdatedAt()));
    }

    /** 登录只回写状态列（失败次数/锁定/最近登录）。
     *  不能 updateById 整行回写：校验密码期间（BCrypt 约 100ms）若并发了换工号或改密，旧登录名/旧密码会被写回去。 */
    private void writeLoginState(Account acc) {
        accountMapper.update(null, new LambdaUpdateWrapper<Account>()
                .eq(Account::getId, acc.getId())
                .set(Account::getFailCount, acc.getFailCount())
                .set(Account::getLockUntil, acc.getLockUntil())
                .set(Account::getLastLoginAt, acc.getLastLoginAt())
                .set(Account::getLastLoginIp, acc.getLastLoginIp())
                .set(Account::getUpdatedAt, acc.getUpdatedAt()));
    }

    public void logout() {
        StpUtil.logout();
    }

    private void logLogin(String loginName, Account acc, boolean success, String ip, String message) {
        try {
            LoginLog entry = new LoginLog();
            entry.setLoginName(loginName);
            entry.setEmpId(acc == null ? null : acc.getEmpId());
            entry.setSuccess(success);
            entry.setIp(ip);
            entry.setMessage(message);
            entry.setCreatedAt(LocalDateTime.now());
            loginLogMapper.insert(entry);
        } catch (Exception e) {
            log.warn("登录日志写入失败: {}", e.getMessage());
        }
    }
}
