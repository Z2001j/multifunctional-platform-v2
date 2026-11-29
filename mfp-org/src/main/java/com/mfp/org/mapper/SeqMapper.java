package com.mfp.org.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 全局序列发号（工号/平台人员ID）：
 * 工号逐个递增且永不复用（需求方确认）→ 短工号 = 姓首字母 + 工号 天然唯一
 */
@Mapper
public interface SeqMapper {

    @Select("SELECT nextval('org.seq_emp_no')")
    long nextEmpNo();

    @Select("SELECT nextval('org.seq_person_id')")
    long nextPersonId();
}
