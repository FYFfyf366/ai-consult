package com.sky.mapper;

import com.sky.annotation.AutoFill;
import com.sky.entity.ConsultationMessage;
import com.sky.enumeration.OperationType;
import com.sky.vo.ConsultationMessageVO;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

/**
 * 会话消息 Mapper
 */
@Mapper
public interface ConsultationMessageMapper {

    @AutoFill(OperationType.INSERT)
    void insert(ConsultationMessage consultationMessage);

    List<ConsultationMessageVO> listBySessionKey(String sessionKey);

    /**
     * 删除会话下的全部消息（删除会话时级联清理）
     */
    void deleteBySessionKey(String sessionKey);

}
