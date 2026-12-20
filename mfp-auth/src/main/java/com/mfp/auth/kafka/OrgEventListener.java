package com.mfp.auth.kafka;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.mfp.api.event.OrgEvent;
import com.mfp.auth.entity.Account;
import com.mfp.auth.mapper.AccountMapper;
import com.mfp.common.KafkaTopics;
import com.mfp.common.json.JsonUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 组织事件消费：
 * EMP_CREATED → 创建登录账号（短工号 + 初始密码，FR-AUTH-01/02）
 * EMP_NO_CHANGED → 更新登录名（旧短工号失效）并踢出旧会话（FR-AUTH-06）
 * EMP_RESIGNED → 停用账号并注销会话（FR-AUTH-07）；EMP_RESIGN_CANCELLED → 重新启用账号
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrgEventListener {

    private final AccountMapper accountMapper;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @KafkaListener(topics = KafkaTopics.ORG_EVENT, groupId = "mfp-auth")
    public void onOrgEvent(String raw) {
        OrgEvent event = raw == null ? null : JsonUtil.fromJson(raw, OrgEvent.class);
        if (event == null || event.getEmpId() == null) {
            return;
        }
        try {
            switch (event.getType()) {
                case OrgEvent.EMP_CREATED -> createAccount(event);
                case OrgEvent.EMP_NO_CHANGED -> updateLoginName(event);
                case OrgEvent.EMP_RESIGNED -> {
                    disableAccount(event.getEmpId());
                    StpUtil.logout(event.getEmpId());
                }
                case OrgEvent.EMP_RESIGN_CANCELLED -> enableAccount(event.getEmpId());
                default -> { /* 其他事件本服务不处理 */ }
            }
            log.info("组织事件已处理: {} {}", event.getType(), event.getEmpId());
        } catch (Exception e) {
            log.warn("组织事件处理失败: {} {}", event.getType(), e.getMessage());
        }
    }

    /** 录入事件 → 生成登录账号：初始密码 = 短工号 + ! */
    private void createAccount(OrgEvent event) {
        if (accountMapper.selectCount(new LambdaQueryWrapper<Account>()
                .eq(Account::getEmpId, event.getEmpId())) > 0) {
            return;
        }
        String shortNo = payloadValue(event, "shortNo");
        Account acc = new Account();
        acc.setEmpId(event.getEmpId());
        acc.setLoginName(shortNo);
        acc.setPasswordHash(encoder.encode(shortNo + "!"));
        acc.setPwdChanged(false);
        acc.setStatus("ACTIVE");
        acc.setFailCount(0);
        acc.setCreatedAt(LocalDateTime.now());
        acc.setUpdatedAt(LocalDateTime.now());
        accountMapper.insert(acc);
    }

    /** 换工号事件 → login_name 更新为新短工号（旧号自然失效）+ 踢出旧会话；
     *  未修改过初始密码的用户，密码同步重置为 新短工号 + ! */
    private void updateLoginName(OrgEvent event) {
        String newShortNo = payloadValue(event, "newShortNo");
        Account acc = accountMapper.selectOne(new LambdaQueryWrapper<Account>()
                .eq(Account::getEmpId, event.getEmpId()));
        if (acc != null && !newShortNo.isBlank()) {
            LambdaUpdateWrapper<Account> update = new LambdaUpdateWrapper<Account>()
                    .eq(Account::getId, acc.getId())
                    .set(Account::getLoginName, newShortNo)
                    .set(Account::getUpdatedAt, LocalDateTime.now());
            if (!Boolean.TRUE.equals(acc.getPwdChanged())) {
                update.set(Account::getPasswordHash, encoder.encode(newShortNo + "!"));
            }
            accountMapper.update(null, update);
        }
        StpUtil.kickout(event.getEmpId());
    }

    private void disableAccount(String empId) {
        Account acc = accountMapper.selectOne(new LambdaQueryWrapper<Account>()
                .eq(Account::getEmpId, empId));
        if (acc != null) {
            updateStatus(acc, "DISABLED");
        }
    }

    private void enableAccount(String empId) {
        Account acc = accountMapper.selectOne(new LambdaQueryWrapper<Account>()
                .eq(Account::getEmpId, empId));
        if (acc != null) {
            updateStatus(acc, "ACTIVE");
        }
    }

    private void updateStatus(Account acc, String status) {
        accountMapper.update(null, new LambdaUpdateWrapper<Account>()
                .eq(Account::getId, acc.getId())
                .set(Account::getStatus, status)
                .set(Account::getUpdatedAt, LocalDateTime.now()));
    }

    private String payloadValue(OrgEvent event, String key) {
        if (event.getPayload() == null) return "";
        Map<String, Object> payload = JsonUtil.fromJson(event.getPayload(),
                new TypeReference<Map<String, Object>>() {
                });
        Object v = payload.get(key);
        return v == null ? "" : String.valueOf(v);
    }
}
