package com.sky.controller.admin;

import com.sky.annotation.RequireAdmin;
import com.sky.dto.ConsultationPageQueryDTO;
import com.sky.dto.ConsultationQaDTO;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.service.ConsultationService;
import com.sky.vo.ConsultDetailVO;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端 - 问诊记录接口
 * <p>
 * 类级**不加** {@link RequireAdmin}：医生也要能查问诊记录（看患者来诊前的描述与导诊结论）。
 * 只有「写入质检备注」属于管理动作，单独在该方法上标注。
 */
@RestController
@RequestMapping("/admin/consultation")
@Slf4j
@Api(tags = "管理端-问诊记录接口")
public class ConsultationController {

    @Autowired
    private ConsultationService consultationService;

    @GetMapping("/page")
    @ApiOperation("问诊记录分页查询")
    public Result<PageResult> page(ConsultationPageQueryDTO consultationPageQueryDTO) {
        return Result.success(consultationService.page(consultationPageQueryDTO));
    }

    @GetMapping("/{sessionKey}/detail")
    @ApiOperation("问诊详情（消息、工具调用、来源、导诊结果）")
    public Result<ConsultDetailVO> detail(@PathVariable String sessionKey) {
        return Result.success(consultationService.detail(sessionKey));
    }

    @RequireAdmin
    @PostMapping("/{sessionKey}/qa")
    @ApiOperation("写入质检备注（仅管理员）")
    public Result<String> qa(@PathVariable String sessionKey, @RequestBody ConsultationQaDTO consultationQaDTO) {
        consultationService.qa(sessionKey, consultationQaDTO);
        return Result.success();
    }

}
