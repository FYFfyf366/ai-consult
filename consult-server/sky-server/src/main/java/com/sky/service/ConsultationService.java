package com.sky.service;

import com.sky.dto.ConsultSessionDTO;
import com.sky.dto.ConsultStreamDTO;
import com.sky.dto.ConsultationPageQueryDTO;
import com.sky.dto.ConsultationQaDTO;
import com.sky.dto.InternalTriageDTO;
import com.sky.result.PageResult;
import com.sky.vo.ConsultDetailVO;
import com.sky.vo.ConsultSessionVO;
import com.sky.vo.ConsultationMessageVO;
import com.sky.vo.TriageRecordVO;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * 问诊会话 / 流式对话业务
 */
public interface ConsultationService {

    /**
     * 新建会话（sessionKey = UUID，与 Agent thread_id 一致）
     */
    ConsultSessionVO createSession(ConsultSessionDTO dto, Long patientId);

    /**
     * 患者会话列表
     */
    List<ConsultSessionVO> listSessions(Long patientId);

    /**
     * 删除会话（同时清理消息与导诊记录）
     */
    void deleteSession(String sessionKey, Long patientId);

    /**
     * 会话消息列表（含工具调用、检索来源）
     */
    List<ConsultationMessageVO> messages(String sessionKey, Long patientId);

    /**
     * 会话最近一次导诊结果
     */
    TriageRecordVO triage(String sessionKey, Long patientId);

    /**
     * 发起流式问诊：后端保存用户消息 -> 调用 Agent -> 逐事件转发 -> 落库助手消息
     */
    SseEmitter stream(ConsultStreamDTO dto);

    /**
     * 管理端问诊记录分页
     */
    PageResult page(ConsultationPageQueryDTO consultationPageQueryDTO);

    /**
     * 管理端问诊详情
     */
    ConsultDetailVO detail(String sessionKey);

    /**
     * 管理端质检备注
     */
    void qa(String sessionKey, ConsultationQaDTO consultationQaDTO);

    /**
     * 内部接口：保存导诊结果，返回记录 id
     */
    Long saveTriage(InternalTriageDTO triageDTO);

}
