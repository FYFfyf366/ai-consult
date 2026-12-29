package com.sky.mapper;

import com.github.pagehelper.Page;
import com.sky.annotation.AutoFill;
import com.sky.dto.ConsultationPageQueryDTO;
import com.sky.entity.ConsultationSession;
import com.sky.enumeration.OperationType;
import com.sky.vo.ConsultSessionVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 问诊会话 Mapper
 */
@Mapper
public interface ConsultationSessionMapper {

    @AutoFill(OperationType.INSERT)
    void insert(ConsultationSession consultationSession);

    @AutoFill(OperationType.UPDATE)
    void update(ConsultationSession consultationSession);

    @Select("select * from consultation_session where session_key = #{sessionKey}")
    ConsultationSession getBySessionKey(String sessionKey);

    void deleteBySessionKey(String sessionKey);

    List<ConsultSessionVO> listByPatientId(Long patientId);

    Page<ConsultSessionVO> pageQuery(ConsultationPageQueryDTO consultationPageQueryDTO);

}
