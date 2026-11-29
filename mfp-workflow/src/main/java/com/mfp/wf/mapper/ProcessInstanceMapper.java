package com.mfp.wf.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mfp.wf.entity.ProcessInstance;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ProcessInstanceMapper extends BaseMapper<ProcessInstance> {
}
