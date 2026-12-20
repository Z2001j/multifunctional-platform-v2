package com.mfp.auth;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;

/**
 * 纯单测引导：LambdaUpdateWrapper.set 会立即解析列名，需要先注册实体表元信息。
 * LambdaQueryWrapper 的条件是惰性解析，Mapper 被 Mock 时不会触发，所以以前的查询类单测不需要。
 */
public final class LambdaCacheBootstrap {

    private LambdaCacheBootstrap() {
    }

    public static <T> void init(Class<T> entityClass) {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), entityClass);
    }
}
