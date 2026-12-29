package com.sky.service.impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.agent.AgentClient;
import com.sky.constant.InternalConstant;
import com.sky.constant.MessageConstant;
import com.sky.context.BaseContext;
import com.sky.dto.ConsultSessionDTO;
import com.sky.dto.ConsultStreamDTO;
import com.sky.dto.ConsultationPageQueryDTO;
import com.sky.dto.ConsultationQaDTO;
import com.sky.dto.InternalAuditDTO;
import com.sky.dto.InternalTriageDTO;
import com.sky.entity.ConsultationMessage;
import com.sky.entity.ConsultationSession;
import com.sky.entity.TriageRecord;
import com.sky.exception.BaseException;
import com.sky.mapper.ConsultationMessageMapper;
import com.sky.mapper.ConsultationSessionMapper;
import com.sky.mapper.TriageRecordMapper;
import com.sky.properties.AgentProperties;
import com.sky.result.PageResult;
import com.sky.service.AuditService;
import com.sky.service.ConsultationService;
import com.sky.utils.SqlUtil;
import com.sky.vo.ConsultDetailVO;
import com.sky.vo.ConsultSessionVO;
import com.sky.vo.ConsultationMessageVO;
import com.sky.vo.TriageRecordVO;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Call;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.BufferedSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 问诊会话 / 流式对话业务实现
 * <p>
 * 流式链路：前端 SSE -> 本服务（SseEmitter）-> Agent（OkHttp 流式读取）-> 逐事件原样转发
 * 落库内容：用户消息、助手消息（intent/tool_calls_json/retrieved_sources_json/model_used）、triage_record
 */
@Service
@Slf4j
public class ConsultationServiceImpl implements ConsultationService {

    @Autowired
    private ConsultationSessionMapper consultationSessionMapper;

    @Autowired
    private ConsultationMessageMapper consultationMessageMapper;

    @Autowired
    private TriageRecordMapper triageRecordMapper;

    @Autowired
    private AgentClient agentClient;

    @Autowired
    private AgentProperties agentProperties;

    @Autowired
    private AuditService auditService;

    @Autowired
    @Qualifier("consultStreamExecutor")
    private ThreadPoolTaskExecutor consultStreamExecutor;

    @Autowired
    private ConsultationPersistService consultationPersistService;

    /**
     * 按 sessionKey 的会话互斥锁：同一会话的流式问诊串行执行，
     * 避免并发下「先查后插」的导诊记录去重失效、消息顺序错乱
     */
    private final ConcurrentHashMap<String, Object> sessionLocks = new ConcurrentHashMap<>();

    @Override
    public ConsultSessionVO createSession(ConsultSessionDTO dto, Long patientId) {
        if (patientId == null) {
            throw new BaseException(MessageConstant.USER_NOT_LOGIN);
        }
        String sessionKey = UUID.randomUUID().toString().replace("-", "");
        ConsultationSession session = ConsultationSession.builder()
                .sessionKey(sessionKey)
                .patientId(patientId)
                .title(dto != null && StringUtils.hasText(dto.getTitle()) ? dto.getTitle() : "新问诊会话")
                .status(InternalConstant.SESSION_ACTIVE)
                .currentStep("created")
                .build();
        consultationSessionMapper.insert(session);
        log.info("新建问诊会话，sessionKey={}，patientId={}", sessionKey, patientId);
        return ConsultSessionVO.builder()
                .id(session.getId())
                .sessionKey(sessionKey)
                .patientId(patientId)
                .title(session.getTitle())
                .status(session.getStatus())
                .currentStep(session.getCurrentStep())
                .messageCount(0)
                .createTime(session.getCreateTime())
                .updateTime(session.getUpdateTime())
                .build();
    }

    @Override
    public List<ConsultSessionVO> listSessions(Long patientId) {
        if (patientId == null) {
            throw new BaseException(MessageConstant.USER_NOT_LOGIN);
        }
        return consultationSessionMapper.listByPatientId(patientId);
    }

    @Override
    public void deleteSession(String sessionKey, Long patientId) {
        ConsultationSession session = getSessionOfPatient(sessionKey, patientId);
        // 先尽力清理 Agent 侧的 LangGraph thread（Agent 未启动时不阻塞本地删除）
        try {
            agentClient.delete("/api/v1/consult/messages?thread_id=" + session.getSessionKey());
        } catch (IOException e) {
            log.warn("清理 Agent 会话 thread 失败（不影响本地删除），sessionKey={}，原因：{}",
                    session.getSessionKey(), e.getMessage());
        }
        consultationMessageMapper.deleteBySessionKey(session.getSessionKey());
        triageRecordMapper.deleteBySessionKey(session.getSessionKey());
        consultationSessionMapper.deleteBySessionKey(session.getSessionKey());
        log.info("删除问诊会话，sessionKey={}", sessionKey);
    }

    @Override
    public List<ConsultationMessageVO> messages(String sessionKey, Long patientId) {
        ConsultationSession session = getSessionOfPatient(sessionKey, patientId);
        return consultationMessageMapper.listBySessionKey(session.getSessionKey());
    }

    @Override
    public TriageRecordVO triage(String sessionKey, Long patientId) {
        ConsultationSession session = getSessionOfPatient(sessionKey, patientId);
        return triageRecordMapper.getLatestBySessionKey(session.getSessionKey());
    }

    @Override
    public SseEmitter stream(ConsultStreamDTO dto) {
        Long patientId = BaseContext.getCurrentId();
        if (patientId == null) {
            throw new BaseException(MessageConstant.USER_NOT_LOGIN);
        }
        if (dto == null || !StringUtils.hasText(dto.getSessionKey()) || !StringUtils.hasText(dto.getMessage())) {
            throw new BaseException("会话标识与消息内容不能为空");
        }
        ConsultationSession session = getSessionOfPatient(dto.getSessionKey(), patientId);

        SseEmitter emitter = new SseEmitter(agentProperties.getStreamTimeout());
        AtomicBoolean aborted = new AtomicBoolean(false);
        AtomicReference<Call> callRef = new AtomicReference<>();

        // 前端断开 / 超时 -> 停止转发并取消 Agent 请求
        emitter.onCompletion(() -> {
            aborted.set(true);
            cancelCall(callRef);
        });
        emitter.onTimeout(() -> {
            log.warn("SSE 超时，sessionKey={}", dto.getSessionKey());
            aborted.set(true);
            cancelCall(callRef);
            emitter.complete();
        });
        emitter.onError(e -> {
            log.warn("SSE 连接异常，sessionKey={}，原因：{}", dto.getSessionKey(), e.getMessage());
            aborted.set(true);
            cancelCall(callRef);
        });

        String message = dto.getMessage().trim();
        try {
            consultStreamExecutor.execute(() -> doStream(emitter, aborted, callRef, session, patientId, message));
        } catch (RejectedExecutionException e) {
            // 线程池使用 AbortPolicy：队列/线程已满时直接拒绝，绝不在 Tomcat 请求线程上执行业务逻辑。
            // 说明：Spring 的 TaskRejectedException 是 RejectedExecutionException 的子类，这里一并覆盖。
            // 注意：本端点 produces=text/event-stream，抛异常会被内容协商转成 406 并把文案丢掉，
            // 因此这里必须走 SSE 事件把原因告诉前端（前端按 done 收尾，所以 error 之后再补 done）。
            log.warn("问诊流式线程池已满，拒绝请求，sessionKey={}，patientId={}", dto.getSessionKey(), patientId);
            String reason = "当前问诊并发已满，请稍后重试";
            try {
                sendEvent(emitter, InternalConstant.SSE_EVENT_ERROR,
                        JSON.toJSONString(java.util.Collections.singletonMap("message", reason)));
                sendEvent(emitter, InternalConstant.SSE_EVENT_DONE,
                        JSON.toJSONString(java.util.Collections.singletonMap("modelUsed", "none")));
            } catch (RuntimeException sendError) {
                log.warn("并发已满提示发送失败，sessionKey={}，原因：{}", dto.getSessionKey(), sendError.getMessage());
            }
            emitter.complete();
        }
        return emitter;
    }

    /**
     * 后台线程：读取 Agent SSE 并转发给前端，结束后持久化
     * 同一 sessionKey 的流式处理在此串行化（Java 8 只有 synchronized，够用）
     */
    private void doStream(SseEmitter emitter, AtomicBoolean aborted, AtomicReference<Call> callRef,
                          ConsultationSession session, Long patientId, String message) {
        String sessionKey = session.getSessionKey();
        final Object lock = sessionLocks.computeIfAbsent(sessionKey, k -> new Object());
        synchronized (lock) {
            try {
                doStreamInternal(emitter, aborted, callRef, session, patientId, message);
            } finally {
                // Java 8 的 ConcurrentHashMap 已提供 remove(key, value)，仅当仍是同一锁对象时才移除
                sessionLocks.remove(sessionKey, lock);
            }
        }
    }

    /**
     * 真正的流式读取与落库逻辑（调用方已持有 sessionKey 对应的互斥锁）
     */
    private void doStreamInternal(SseEmitter emitter, AtomicBoolean aborted, AtomicReference<Call> callRef,
                                  ConsultationSession session, Long patientId, String message) {
        String sessionKey = session.getSessionKey();
        Collected collected = new Collected();

        // 1、保存用户消息 + 首条消息作为会话标题
        saveUserMessage(session, message);

        // 2、调用 Agent 流式接口
        Call call = agentClient.newConsultStreamCall(sessionKey, patientId, message);
        callRef.set(call);
        try (Response response = call.execute()) {
            if (!response.isSuccessful()) {
                String bodyText = response.body() == null ? "" : response.body().string();
                throw new IOException("Agent 返回状态码 " + response.code() + "，响应：" + preview(bodyText));
            }
            ResponseBody body = response.body();
            if (body == null) {
                throw new IOException("Agent 响应体为空");
            }
            readSse(body.source(), emitter, aborted, collected);
        } catch (ClientAbortedException e) {
            log.info("前端已断开，停止转发，sessionKey={}", sessionKey);
        } catch (Exception e) {
            log.error("与 Agent 流式通信异常，sessionKey={}", sessionKey, e);
            if (!aborted.get()) {
                collected.errorMessage = "智能问诊服务（Agent）当前不可达（" + agentProperties.getBaseUrl() + "）："
                        + e.getMessage() + "。本轮未获得任何问诊结论，请确认 Agent 服务已启动（默认 http://127.0.0.1:8010）后重试。";
                try {
                    sendEvent(emitter, InternalConstant.SSE_EVENT_ERROR,
                            JSON.toJSONString(java.util.Collections.singletonMap("message", collected.errorMessage)));
                } catch (RuntimeException sendError) {
                    log.info("错误事件发送失败（前端可能已断开），sessionKey={}", sessionKey);
                }
            }
        } finally {
            callRef.set(null);
            persistResult(session, message, collected, aborted.get());
            try {
                emitter.complete();
            } catch (Exception e) {
                log.debug("SSE 结束（客户端可能已断开），sessionKey={}", sessionKey);
            }
        }
    }

    /**
     * 逐行解析 Agent 的 SSE 输出并原样转发
     */
    private void readSse(BufferedSource source, SseEmitter emitter, AtomicBoolean aborted, Collected collected)
            throws IOException {
        String currentEvent = null;
        StringBuilder dataBuffer = new StringBuilder();
        String line;
        while (!aborted.get() && (line = source.readUtf8Line()) != null) {
            if (line.isEmpty()) {
                // 空行表示一个事件结束
                if (currentEvent != null && dataBuffer.length() > 0) {
                    dispatch(emitter, currentEvent, dataBuffer.toString(), collected);
                }
                currentEvent = null;
                dataBuffer.setLength(0);
                continue;
            }
            if (line.startsWith(":")) {
                // 心跳/注释行
                continue;
            }
            if (line.startsWith("event:")) {
                currentEvent = line.substring("event:".length()).trim();
                continue;
            }
            if (line.startsWith("data:")) {
                String value = line.substring("data:".length());
                if (value.startsWith(" ")) {
                    value = value.substring(1);
                }
                if (dataBuffer.length() > 0) {
                    dataBuffer.append('\n');
                }
                dataBuffer.append(value);
                continue;
            }
            if (currentEvent == null && line.trim().startsWith("{")) {
                // 兼容只发 data 的实现
                dataBuffer.append(line);
            }
        }
        // 处理结尾没有空行的事件
        if (!aborted.get() && currentEvent != null && dataBuffer.length() > 0) {
            dispatch(emitter, currentEvent, dataBuffer.toString(), collected);
        }
    }

    /**
     * 事件分发：记录可追溯信息 + 原样转发前端
     */
    private void dispatch(SseEmitter emitter, String event, String data, Collected collected) {
        JSONObject json = parseJson(data);
        switch (event) {
            case InternalConstant.SSE_EVENT_TOKEN:
                String text = json == null ? data : json.getString("text");
                if (text != null) {
                    collected.text.append(text);
                }
                break;
            case InternalConstant.SSE_EVENT_STEP:
                if (json != null && json.getString("step") != null) {
                    collected.lastStep = json.getString("step");
                }
                break;
            case InternalConstant.SSE_EVENT_TOOL_CALL:
            case InternalConstant.SSE_EVENT_TOOL_RESULT:
                collected.toolCalls.add(data);
                break;
            case InternalConstant.SSE_EVENT_SOURCE:
                collected.sources.add(data);
                break;
            case InternalConstant.SSE_EVENT_TRIAGE:
                if (json != null) {
                    collected.triage = json;
                }
                break;
            case InternalConstant.SSE_EVENT_DONE:
                if (json != null) {
                    collected.modelUsed = firstNonNull(json.getString("modelUsed"), json.getString("model_used"));
                    collected.intent = json.getString("intent");
                }
                break;
            case InternalConstant.SSE_EVENT_ERROR:
                collected.errorMessage = json == null ? data : json.getString("message");
                break;
            default:
                log.debug("收到未定义事件 {}，data={}", event, preview(data));
                break;
        }
        sendEvent(emitter, event, data);
    }

    /**
     * 转发单个事件给前端（data 为原始 JSON 字符串）
     */
    private void sendEvent(SseEmitter emitter, String event, String data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data, MediaType.TEXT_PLAIN));
        } catch (IOException | IllegalStateException e) {
            // 前端已断开，抛出运行时异常终止读取循环
            throw new ClientAbortedException("前端连接已断开", e);
        }
    }

    /**
     * 保存用户消息，并在首条消息时更新会话标题
     */
    private void saveUserMessage(ConsultationSession session, String message) {
        ConsultationMessage userMessage = ConsultationMessage.builder()
                .sessionKey(session.getSessionKey())
                .role(InternalConstant.ROLE_USER)
                .content(message)
                .createTime(LocalDateTime.now())
                .build();
        consultationMessageMapper.insert(userMessage);

        if (!StringUtils.hasText(session.getTitle()) || "新问诊会话".equals(session.getTitle())) {
            ConsultationSession update = ConsultationSession.builder()
                    .sessionKey(session.getSessionKey())
                    .title(message.length() > 30 ? message.substring(0, 30) : message)
                    .build();
            consultationSessionMapper.update(update);
        }
    }

    /**
     * 落库助手消息、导诊记录与会话状态
     * <p>
     * 规则：
     * 1、被中止（前端断开 / 超时 / 取消）时，本轮回答是被截断的，不能当作完整回答入库，
     * 因此不写 assistant 消息、也不写 triage_record，只保留流开始前已保存的用户消息；
     * 2、模型/Agent 没产出任何回答文本（只有 error 事件）时，同样不写 assistant 消息——
     * 否则「Agent 当前不可达」这类运维提示会被当成助手回答存进病史，
     * 既污染问诊记录，又会在下一轮被 checkpoint 回灌给模型；
     * 3、正常结束时，把「助手消息 + triage_record + 会话状态」交给
     * {@link ConsultationPersistService#persist} 在单个事务里统一写入（任一步失败整批回滚）。
     */
    private void persistResult(ConsultationSession session, String userMessage, Collected collected, boolean aborted) {
        String sessionKey = session.getSessionKey();
        if (aborted) {
            log.warn("问诊流被中止，本轮内容视为不完整，跳过助手消息与导诊记录落库，sessionKey={}，已采集字符数={}",
                    sessionKey, collected.text.length());
            return;
        }
        if (collected.text.length() == 0 && collected.triage == null) {
            // 连导诊结论都没有，本轮没有任何可留痕的内容，直接跳过（不写助手消息）
            log.warn("本轮没有任何回答文本与导诊结论（仅有错误事件），跳过落库，sessionKey={}，错误={}",
                    sessionKey, collected.errorMessage);
            return;
        }
        // 注意：errorMessage 绝不作为助手回答内容入库——那是运维提示，不是模型结论。
        // 没有回答文本时传 null，ConsultationPersistService 会跳过助手消息但保留导诊记录。
        String content = collected.text.length() > 0 ? collected.text.toString() : null;
        try {
            // 先把 JSON 序列化成字符串，避免把 fastjson 对象引用带进事务
            String toolCallsJson = collected.toolCalls.isEmpty() ? null : JSON.toJSONString(collected.toolCalls);
            String sourcesJson = collected.sources.isEmpty() ? null : JSON.toJSONString(collected.sources);

            TriageRecord triageRecord = null;
            if (collected.triage != null) {
                Map<String, Object> symptoms = new HashMap<>();
                symptoms.put("userMessage", userMessage);
                symptoms.put("triage", collected.triage);
                triageRecord = TriageRecord.builder()
                        .sessionKey(sessionKey)
                        .patientId(session.getPatientId())
                        .symptomsJson(JSON.toJSONString(symptoms))
                        .durationText(collected.triage.getString("durationText"))
                        .severity(collected.triage.getString("severity"))
                        .redFlag(Boolean.TRUE.equals(collected.triage.getBoolean("redFlag")) ? 1 : 0)
                        .recommendedDepartmentId(collected.triage.getLong("departmentId"))
                        .recommendedDepartmentName(collected.triage.getString("departmentName"))
                        .recommendedLevel(collected.triage.getString("level"))
                        .explanation(collected.triage.getString("reason"))
                        .modelUsed(collected.modelUsed)
                        .createTime(LocalDateTime.now())
                        .build();
            }

            ConsultationPersistService.PersistParam param = ConsultationPersistService.PersistParam.builder()
                    .sessionKey(sessionKey)
                    .assistantContent(content)
                    .intent(collected.intent)
                    .toolCallsJson(toolCallsJson)
                    .retrievedSourcesJson(sourcesJson)
                    .modelUsed(collected.modelUsed)
                    .currentStep(collected.lastStep)
                    .summary(collected.triage == null ? null : collected.triage.getString("reason"))
                    .triageRecord(triageRecord)
                    .build();
            consultationPersistService.persist(param);
        } catch (Exception e) {
            // 事务已整批回滚：这里记录错误日志并明确标记「需要告警」，不再静默忽略
            log.error("【需要告警】问诊结果落库失败并已整批回滚，sessionKey={}，patientId={}，请人工核查本轮会话",
                    sessionKey, session.getPatientId(), e);
        }
    }

    @Override
    public PageResult page(ConsultationPageQueryDTO consultationPageQueryDTO) {
        // LIKE 通配符转义（% _ !），与 mapper 中的 escape '!' 配合
        consultationPageQueryDTO.setSessionKey(SqlUtil.escapeLike(consultationPageQueryDTO.getSessionKey()));
        PageHelper.startPage(consultationPageQueryDTO.getPage(), consultationPageQueryDTO.getPageSize());
        Page<ConsultSessionVO> page = consultationSessionMapper.pageQuery(consultationPageQueryDTO);
        return new PageResult(page.getTotal(), page.getResult());
    }

    @Override
    public ConsultDetailVO detail(String sessionKey) {
        ConsultationSession session = consultationSessionMapper.getBySessionKey(sessionKey);
        if (session == null) {
            throw new BaseException(MessageConstant.SESSION_NOT_FOUND);
        }
        List<ConsultationMessageVO> messages = consultationMessageMapper.listBySessionKey(sessionKey);
        TriageRecordVO triage = triageRecordMapper.getLatestBySessionKey(sessionKey);
        ConsultSessionVO sessionVO = ConsultSessionVO.builder()
                .id(session.getId())
                .sessionKey(session.getSessionKey())
                .patientId(session.getPatientId())
                .title(session.getTitle())
                .status(session.getStatus())
                .currentStep(session.getCurrentStep())
                .summary(session.getSummary())
                .messageCount(messages == null ? 0 : messages.size())
                .createTime(session.getCreateTime())
                .updateTime(session.getUpdateTime())
                .build();
        return ConsultDetailVO.builder().session(sessionVO).messages(messages).triage(triage).build();
    }

    @Override
    public void qa(String sessionKey, ConsultationQaDTO consultationQaDTO) {
        ConsultationSession session = consultationSessionMapper.getBySessionKey(sessionKey);
        if (session == null) {
            throw new BaseException(MessageConstant.SESSION_NOT_FOUND);
        }
        if (!StringUtils.hasText(consultationQaDTO.getRemark())) {
            throw new BaseException("质检备注不能为空");
        }
        // 质检备注写入审计日志，便于追溯（action=consultation_qa）
        Map<String, Object> detail = new HashMap<>();
        detail.put("remark", consultationQaDTO.getRemark());
        detail.put("score", consultationQaDTO.getScore());

        InternalAuditDTO auditDTO = new InternalAuditDTO();
        auditDTO.setUserId(BaseContext.getCurrentId());
        auditDTO.setUserType(InternalConstant.USER_TYPE_EMPLOYEE);
        auditDTO.setAction("consultation_qa");
        auditDTO.setTarget(sessionKey);
        auditDTO.setDetail(JSON.toJSONString(detail));
        auditService.save(auditDTO);
        log.info("写入选质问诊质检备注，sessionKey={}", sessionKey);
    }

    @Override
    public Long saveTriage(InternalTriageDTO triageDTO) {
        if (!StringUtils.hasText(triageDTO.getSessionKey())) {
            throw new BaseException("sessionKey 不能为空");
        }
        Map<String, Object> symptoms = new HashMap<>();
        symptoms.put("symptoms", triageDTO.getSymptoms());
        TriageRecord record = TriageRecord.builder()
                .sessionKey(triageDTO.getSessionKey())
                .patientId(triageDTO.getPatientId())
                .symptomsJson(JSON.toJSONString(symptoms))
                .durationText(triageDTO.getDurationText())
                .severity(triageDTO.getSeverity())
                .redFlag(Boolean.TRUE.equals(triageDTO.getRedFlag()) ? 1 : 0)
                .recommendedDepartmentId(triageDTO.getRecommendedDepartmentId())
                .recommendedDepartmentName(triageDTO.getRecommendedDepartmentName())
                .recommendedLevel(triageDTO.getRecommendedLevel())
                .explanation(triageDTO.getExplanation())
                .modelUsed(triageDTO.getModelUsed())
                .createTime(LocalDateTime.now())
                .build();
        // 导诊记录去重写入统一交给事务服务：Agent 回写与 SSE 落库可能提交同一结论
        Long id = consultationPersistService.saveTriageIfAbsent(record);
        log.info("内部接口保存导诊结果，sessionKey={}，id={}", record.getSessionKey(), id);
        return id;
    }

    /**
     * 查询会话并校验归属：patientId 为空直接判为未登录，
     * 归属比较用 Objects.equals，避免任何一侧为 null 时绕过越权校验
     */
    private ConsultationSession getSessionOfPatient(String sessionKey, Long patientId) {
        if (patientId == null) {
            throw new BaseException(MessageConstant.USER_NOT_LOGIN);
        }
        ConsultationSession session = consultationSessionMapper.getBySessionKey(sessionKey);
        if (session == null) {
            throw new BaseException(MessageConstant.SESSION_NOT_FOUND);
        }
        if (!Objects.equals(patientId, session.getPatientId())) {
            throw new BaseException(MessageConstant.SESSION_NO_PERMISSION);
        }
        return session;
    }

    private void cancelCall(AtomicReference<Call> callRef) {
        Call call = callRef.getAndSet(null);
        if (call != null && !call.isCanceled()) {
            call.cancel();
        }
    }

    private JSONObject parseJson(String data) {
        if (!StringUtils.hasText(data)) {
            return null;
        }
        try {
            return JSON.parseObject(data);
        } catch (Exception e) {
            log.debug("SSE 事件 data 非 JSON 对象：{}", preview(data));
            return null;
        }
    }

    private String firstNonNull(String first, String second) {
        return StringUtils.hasText(first) ? first : second;
    }

    private String preview(String text) {
        if (text == null) {
            return "";
        }
        return text.length() > 300 ? text.substring(0, 300) + "..." : text;
    }

    /**
     * 单次流式对话的采集状态
     */
    private static class Collected {
        private final StringBuilder text = new StringBuilder();
        private final List<String> toolCalls = new ArrayList<>();
        private final List<String> sources = new ArrayList<>();
        private JSONObject triage;
        private String modelUsed;
        private String intent;
        private String lastStep;
        private String errorMessage;
    }

    /**
     * 前端断开时用于中断读取循环的运行时异常
     */
    private static class ClientAbortedException extends RuntimeException {
        ClientAbortedException(String message, Throwable cause) {
            super(message, cause);
        }
    }

}
