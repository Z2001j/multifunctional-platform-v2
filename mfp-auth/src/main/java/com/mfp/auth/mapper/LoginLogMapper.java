package com.mfp.auth.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mfp.auth.entity.LoginLog;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface LoginLogMapper extends BaseMapper<LoginLog> {
}
