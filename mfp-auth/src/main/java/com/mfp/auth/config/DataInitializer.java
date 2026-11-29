package com.mfp.auth.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mfp.auth.entity.Account;
import com.mfp.auth.mapper.AccountMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 初始化内置管理员密码（Flyway 无法生成 BCrypt）：
 * 种子数据 password_hash='__INIT__' → 启动时写入 a00000001! 的哈希
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements ApplicationRunner {

    private final AccountMapper accountMapper;

    @Override
    public void run(org.springframework.boot.ApplicationArguments args) {
        Account acc = accountMapper.selectOne(new LambdaQueryWrapper<Account>()
                .eq(Account::getPasswordHash, "__INIT__"));
        if (acc != null) {
            acc.setPasswordHash(new BCryptPasswordEncoder().encode("a00000001!"));
            acc.setUpdatedAt(LocalDateTime.now());
            accountMapper.updateById(acc);
            log.info("内置管理员 a00000001 初始密码已初始化（首次登录须修改）");
        }
    }
}
