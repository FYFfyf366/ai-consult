package com.sky.service.impl;

import com.sky.constant.InternalConstant;
import com.sky.entity.ConsultationMessage;
import com.sky.entity.ConsultationSession;
import com.sky.entity.TriageRecord;
import com.sky.mapper.ConsultationMessageMapper;
import com.sky.mapper.ConsultationSessionMapper;
import com.sky.mapper.TriageRecordMapper;
import com.sky.vo.TriageRecordVO;
import lombok.Builder;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 问诊结果落库专用服务
 * <p>
 * 单独抽成一个 Bean 的目的是让「助手消息 + triage_record + 会话状态」三处写入落在同一个事务里：
 * 由 Spring 代理统一开启/提交/回滚，任一步失败整批回滚并向上抛出，
 * 由调用方（{@link ConsultationServiceImpl} 的流式后台线程）记日志并触发告警，
 * 而不是像原来那样在同一个方法内 try-catch 把异常静默吞掉。
 * <p>
 * 说明：调用方负责把 fastjson 的 JSONArray/JSONObject 提前序列化为字符串再传入，
 * 避免跨事务传递可变 JSON 对象引用。
 */
@Service
@Slf4j
public class ConsultationPersistService {

    @Autowired
    private ConsultationMessageMapper consultationMessageMapper;

    @Autowired
    private ConsultationSessionMapper consultationSessionMapper;

    @Autowired
    private TriageRecordMapper triageRecordMapper;

    /**
     * 统一落库入口：助手消息 + 导诊记录 + 会话状态（单事务）
     *
     * @param param 落库参数（其中的 JSON 字段均已由调用方序列化为字符串）
     */
    @Transactional(rollbackFor = Exception.class)
    public void persist(PersistParam param) {
        if (param == null || !StringUtils.hasText(param.getSessionKey())) {
            throw new IllegalArgumentException("落库参数不合法：sessionKey 不能为空");
        }
        String sessionKey = param.getSessionKey();

        // 1、助手消息（仅当有内容时写入）
        if (StringUtils.hasText(param.getAssistantContent())) {
            ConsultationMessage assistantMessage = ConsultationMessage.builder()
                    .sessionKey(sessionKey)
                    .role(InternalConstant.ROLE_ASSISTANT)
                    .content(param.getAssistantContent())
                    .intent(param.getIntent())
                    .toolCallsJson(param.getToolCallsJson())
                    .retrievedSourcesJson(param.getRetrievedSourcesJson())
                    .modelUsed(param.getModelUsed())
                    .createTime(LocalDateTime.now())
                    .build();
            consultationMessageMapper.insert(assistantMessage);
        }

        // 2、导诊记录（去重后写入）
        if (param.getTriageRecord() != null) {
            Long triageId = saveTriageIfAbsent(param.getTriageRecord());
            log.info("写入导诊记录，sessionKey={}，departmentId={}，level={}，id={}",
                    sessionKey, param.getTriageRecord().getRecommendedDepartmentId(),
                    param.getTriageRecord().getRecommendedLevel(), triageId);
        }

        // 3、会话状态（当前步骤 / 摘要）
        if (StringUtils.hasText(param.getCurrentStep()) || StringUtils.hasText(param.getSummary())) {
            ConsultationSession update = ConsultationSession.builder()
                    .sessionKey(sessionKey)
                    .currentStep(param.getCurrentStep())
                    .summary(param.getSummary())
                    .build();
            consultationSessionMapper.update(update);
        }
    }

    /**
     * 导诊记录去重写入：Agent 回写与 SSE 事件落库可能提交同一结论，
     * 按“会话 + 科室 + 紧急程度 + 理由”判重，避免同一结论重复入库。
     * 该方法本身也是事务方法，可被内部接口单独调用。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long saveTriageIfAbsent(TriageRecord record) {
        if (record == null) {
            return null;
        }
        TriageRecordVO latest = triageRecordMapper.getLatestBySessionKey(record.getSessionKey());
        if (latest != null
                && Objects.equals(latest.getRecommendedDepartmentId(), record.getRecommendedDepartmentId())
                && Objects.equals(latest.getRecommendedLevel(), record.getRecommendedLevel())
                && latest.getExplanation() != null
                && latest.getExplanation().equals(record.getExplanation())) {
            log.info("导诊结果重复提交，跳过写入，sessionKey={}，已存在 id={}",
                    record.getSessionKey(), latest.getId());
            return latest.getId();
        }
        triageRecordMapper.insert(record);
        return record.getId();
    }

    /**
     * 落库参数（纯数据，无 MyBatis/事务上下文引用）
     */
    @Data
    @Builder
    public static class PersistParam {

        /** 会话标识 */
        private String sessionKey;

        /** 助手回答正文（为空则不写助手消息） */
        private String assistantContent;

        /** 意图 */
        private String intent;

        /** 工具调用记录 JSON 字符串（已序列化） */
        private String toolCallsJson;

        /** 检索来源 JSON 字符串（已序列化） */
        private String retrievedSourcesJson;

        /** 本轮使用的模型 */
        private String modelUsed;

        /** 会话当前步骤 */
        private String currentStep;

        /** 会话摘要 */
        private String summary;

        /** 导诊记录（可为 null） */
        private TriageRecord triageRecord;

    }

}
