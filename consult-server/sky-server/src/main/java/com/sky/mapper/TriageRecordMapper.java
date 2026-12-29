package com.sky.mapper;

import com.sky.annotation.AutoFill;
import com.sky.entity.TriageRecord;
import com.sky.enumeration.OperationType;
import com.sky.vo.TriageRecordVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 导诊结果 Mapper
 */
@Mapper
public interface TriageRecordMapper {

    @AutoFill(OperationType.INSERT)
    void insert(TriageRecord triageRecord);

    /**
     * 查询会话最近一次导诊结果
     */
    @Select("select * from triage_record where session_key = #{sessionKey} order by id desc limit 1")
    TriageRecordVO getLatestBySessionKey(String sessionKey);

    /**
     * 删除会话下的导诊记录
     */
    void deleteBySessionKey(String sessionKey);

}
