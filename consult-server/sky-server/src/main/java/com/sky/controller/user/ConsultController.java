package com.sky.controller.user;

import com.sky.context.BaseContext;
import com.sky.dto.ConsultSessionDTO;
import com.sky.dto.ConsultStreamDTO;
import com.sky.exception.BaseException;
import com.sky.result.Result;
import com.sky.service.ConsultationService;
import com.sky.vo.ConsultSessionVO;
import com.sky.vo.ConsultationMessageVO;
import com.sky.vo.TriageRecordVO;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * 患者端 - 智能问诊接口
 */
@RestController
@RequestMapping("/user/consult")
@Slf4j
@Api(tags = "患者端-智能问诊接口")
public class ConsultController {

    @Autowired
    private ConsultationService consultationService;

    @GetMapping("/session/list")
    @ApiOperation("我的会话列表")
    public Result<List<ConsultSessionVO>> sessionList() {
        return Result.success(consultationService.listSessions(currentPatientId()));
    }

    @PostMapping("/session")
    @ApiOperation("新建会话")
    public Result<ConsultSessionVO> createSession(@RequestBody(required = false) ConsultSessionDTO consultSessionDTO) {
        return Result.success(consultationService.createSession(consultSessionDTO, currentPatientId()));
    }

    @DeleteMapping("/session/{sessionKey}")
    @ApiOperation("删除会话（同时清理消息与导诊记录）")
    public Result<String> deleteSession(@PathVariable String sessionKey) {
        consultationService.deleteSession(sessionKey, currentPatientId());
        return Result.success();
    }

    @GetMapping("/session/{sessionKey}/messages")
    @ApiOperation("会话消息列表（含工具调用与检索来源）")
    public Result<List<ConsultationMessageVO>> messages(@PathVariable String sessionKey) {
        return Result.success(consultationService.messages(sessionKey, currentPatientId()));
    }

    @GetMapping("/session/{sessionKey}/triage")
    @ApiOperation("最近一次导诊结果")
    public Result<TriageRecordVO> triage(@PathVariable String sessionKey) {
        return Result.success(consultationService.triage(sessionKey, currentPatientId()));
    }

    /**
     * 流式问诊：返回 text/event-stream，事件包含 token/step/tool_call/tool_result/source/triage/done/error
     */
    @PostMapping(value = "/stream", produces = "text/event-stream;charset=UTF-8")
    @ApiOperation("流式问诊（SSE）")
    public SseEmitter stream(@RequestBody ConsultStreamDTO consultStreamDTO) {
        log.info("发起流式问诊，sessionKey={}，patientId={}",
                consultStreamDTO == null ? null : consultStreamDTO.getSessionKey(), BaseContext.getCurrentId());
        return consultationService.stream(consultStreamDTO);
    }

    private Long currentPatientId() {
        Long patientId = BaseContext.getCurrentId();
        if (patientId == null) {
            throw new BaseException("未获取到当前登录患者");
        }
        return patientId;
    }

}
