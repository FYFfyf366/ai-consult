package com.sky.controller.internal;

import com.sky.constant.InternalConstant;
import com.sky.constant.StatusConstant;
import com.sky.dto.InternalAppointmentDTO;
import com.sky.dto.InternalAuditDTO;
import com.sky.dto.InternalTriageDTO;
import com.sky.entity.KnowledgeDoc;
import com.sky.entity.LlmModel;
import com.sky.entity.PromptConfig;
import com.sky.exception.BaseException;
import com.sky.result.Result;
import com.sky.service.AppointmentService;
import com.sky.service.AuditService;
import com.sky.service.ConsultationService;
import com.sky.service.DepartmentService;
import com.sky.service.DoctorService;
import com.sky.service.HisChangeService;
import com.sky.service.KnowledgeService;
import com.sky.service.LlmModelService;
import com.sky.service.PatientService;
import com.sky.service.PromptConfigService;
import com.sky.service.ScheduleService;
import com.sky.vo.AppointmentCreateVO;
import com.sky.vo.DoctorVO;
import com.sky.vo.HisChangeVO;
import com.sky.vo.InternalDepartmentVO;
import com.sky.vo.InternalKnowledgeDocVO;
import com.sky.vo.InternalPatientVO;
import com.sky.vo.KnowledgeSearchVO;
import com.sky.vo.ScheduleVO;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Agent 内部工具接口（Header X-Internal-Token 校验，由 InternalTokenInterceptor 完成）
 * 所有接口统一返回 Result（code=1），Agent 侧解析 data 字段
 */
@RestController
@RequestMapping("/internal/tools")
@Slf4j
@Api(tags = "Agent内部工具接口")
public class InternalToolsController {

    @Autowired
    private DepartmentService departmentService;

    @Autowired
    private DoctorService doctorService;

    @Autowired
    private ScheduleService scheduleService;

    @Autowired
    private HisChangeService hisChangeService;

    @Autowired
    private PatientService patientService;

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private KnowledgeService knowledgeService;

    @Autowired
    private ConsultationService consultationService;

    @Autowired
    private LlmModelService llmModelService;

    @Autowired
    private PromptConfigService promptConfigService;

    @Autowired
    private AuditService auditService;

    @GetMapping("/departments")
    @ApiOperation("查询科室（名称/简介/编码模糊匹配）")
    public Result<List<InternalDepartmentVO>> departments(@RequestParam(required = false) String keyword) {
        List<InternalDepartmentVO> result = departmentService.list(keyword, StatusConstant.ENABLE).stream()
                .map(d -> InternalDepartmentVO.builder()
                        .id(d.getId())
                        .name(d.getName())
                        .code(d.getCode())
                        .location(d.getLocation())
                        .description(d.getDescription())
                        .build())
                .collect(Collectors.toList());
        return Result.success(result);
    }

    @GetMapping("/doctors")
    @ApiOperation("查询医生")
    public Result<List<DoctorVO>> doctors(@RequestParam(required = false) Long departmentId,
                                          @RequestParam(required = false) String keyword) {
        return Result.success(doctorService.list(positiveOrNull(departmentId), keyword, StatusConstant.ENABLE));
    }

    @GetMapping("/schedules")
    @ApiOperation("查询排班与剩余号源")
    public Result<List<ScheduleVO>> schedules(@RequestParam(required = false) Long doctorId,
                                              @RequestParam(required = false) Long departmentId,
                                              @RequestParam(required = false) String date,
                                              @RequestParam(required = false) String shift) {
        return Result.success(scheduleService.list(positiveOrNull(doctorId), positiveOrNull(departmentId),
                parseDate(date), StringUtils.hasText(shift) ? shift : null, null));
    }

    @GetMapping("/his-changes")
    @ApiOperation("查询当日停诊/加号")
    public Result<List<HisChangeVO>> hisChanges(@RequestParam(required = false) String date,
                                                @RequestParam(required = false) Long doctorId,
                                                @RequestParam(required = false) Long departmentId) {
        return Result.success(hisChangeService.list(parseDate(date), positiveOrNull(doctorId),
                positiveOrNull(departmentId), null));
    }

    @GetMapping("/patients/{id}")
    @ApiOperation("查询患者档案（过敏史/既往史）")
    public Result<InternalPatientVO> patient(@PathVariable Long id) {
        return Result.success(patientService.getProfileForAgent(id));
    }

    @PostMapping("/appointments")
    @ApiOperation("创建预约（扣减号源）")
    public Result<AppointmentCreateVO> createAppointment(@RequestBody InternalAppointmentDTO dto) {
        AppointmentCreateVO vo = appointmentService.createForAgent(dto);
        Map<String, Object> auditDetail = new HashMap<>();
        auditDetail.put("appointmentNo", vo.getAppointmentNo());
        auditDetail.put("scheduleId", dto.getScheduleId());
        saveAudit(dto.getPatientId(), InternalConstant.USER_TYPE_PATIENT, "create_appointment",
                String.valueOf(vo.getId()), auditDetail.toString());
        return Result.success(vo);
    }

    @GetMapping("/knowledge/search")
    @ApiOperation("知识检索（MySQL 关键词兜底检索）")
    public Result<List<KnowledgeSearchVO>> searchKnowledge(@RequestParam(required = false) String keyword,
                                                           @RequestParam(required = false, defaultValue = "4") Integer topK) {
        int limit = topK == null || topK <= 0 ? 4 : Math.min(topK, 20);
        return Result.success(knowledgeService.search(keyword, limit));
    }

    @GetMapping("/knowledge/docs")
    @ApiOperation("已发布知识文档（供 Agent 重建 Milvus 索引）")
    public Result<List<InternalKnowledgeDocVO>> knowledgeDocs(@RequestParam(required = false, defaultValue = "published") String status) {
        if (!InternalConstant.DOC_PUBLISHED.equals(status)) {
            log.warn("knowledge/docs 仅支持 status=published，收到 status={}", status);
            return Result.success(new ArrayList<>());
        }
        List<KnowledgeDoc> docs = knowledgeService.listPublished();
        List<InternalKnowledgeDocVO> result = docs.stream()
                .map(d -> InternalKnowledgeDocVO.builder()
                        .id(d.getId())
                        .title(d.getTitle())
                        .category(d.getCategory())
                        .content(d.getContent())
                        .source(d.getSource())
                        .build())
                .collect(Collectors.toList());
        return Result.success(result);
    }

    @PostMapping("/triage-records")
    @ApiOperation("保存导诊结果")
    public Result<Map<String, Object>> saveTriage(@RequestBody InternalTriageDTO triageDTO) {
        Long id = consultationService.saveTriage(triageDTO);
        Map<String, Object> data = new HashMap<>();
        data.put("id", id);
        return Result.success(data);
    }

    /**
     * 启用的模型配置：返回值含明文 api_key（Agent 侧调用模型必需），
     * 因此仅限携带合法 X-Internal-Token 的内部调用访问（由 InternalTokenInterceptor 校验），
     * 严禁把该接口暴露到管理端或公网。
     */
    @GetMapping("/models")
    @ApiOperation("启用的模型配置（含明文 api_key，仅限内部令牌调用）")
    public Result<List<LlmModel>> models() {
        return Result.success(llmModelService.listEnabled());
    }

    @GetMapping("/prompts")
    @ApiOperation("读取提示词配置（Agent 启动时加载系统提示词）")
    public Result<Map<String, Object>> prompt(@RequestParam(required = false, defaultValue = "consult_system") String key) {
        PromptConfig target = promptConfigService.list().stream()
                .filter(p -> key.equals(p.getConfigKey()))
                .findFirst()
                .orElse(null);
        Map<String, Object> data = new HashMap<>();
        if (target == null) {
            log.warn("未配置提示词 key={}", key);
            return Result.success(data);
        }
        data.put("configKey", target.getConfigKey());
        data.put("content", target.getContent());
        return Result.success(data);
    }

    @PostMapping("/audit")
    @ApiOperation("写操作日志")
    public Result<Map<String, Object>> audit(@RequestBody InternalAuditDTO auditDTO) {
        auditService.save(auditDTO);
        Map<String, Object> data = new HashMap<>();
        data.put("ok", true);
        return Result.success(data);
    }

    private void saveAudit(Long userId, String userType, String action, String target, String detail) {
        InternalAuditDTO auditDTO = new InternalAuditDTO();
        auditDTO.setUserId(userId);
        auditDTO.setUserType(userType);
        auditDTO.setAction(action);
        auditDTO.setTarget(target);
        auditDTO.setDetail(detail);
        auditService.save(auditDTO);
    }

    /**
     * Agent 侧常用 0 表示“不过滤”
     */
    private Long positiveOrNull(Long value) {
        return value == null || value <= 0 ? null : value;
    }

    private LocalDate parseDate(String date) {
        if (!StringUtils.hasText(date)) {
            return null;
        }
        try {
            return LocalDate.parse(date.trim());
        } catch (DateTimeParseException e) {
            throw new BaseException("日期格式不正确，应为 yyyy-MM-dd，实际：" + date);
        }
    }

}
