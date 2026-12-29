package com.sky.controller.user;

import com.sky.context.BaseContext;
import com.sky.dto.AppointmentCreateDTO;
import com.sky.exception.BaseException;
import com.sky.result.Result;
import com.sky.service.AppointmentService;
import com.sky.vo.AppointmentCreateVO;
import com.sky.vo.AppointmentVO;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 患者端 - 预约接口
 */
@RestController
@RequestMapping("/user/appointment")
@Slf4j
@Api(tags = "患者端-预约接口")
public class AppointmentController {

    @Autowired
    private AppointmentService appointmentService;

    @PostMapping
    @ApiOperation("创建预约（扣减号源）")
    public Result<AppointmentCreateVO> create(@RequestBody AppointmentCreateDTO appointmentCreateDTO) {
        return Result.success(appointmentService.create(appointmentCreateDTO, currentPatientId()));
    }

    @GetMapping("/list")
    @ApiOperation("我的预约列表")
    public Result<List<AppointmentVO>> list(@RequestParam(required = false) String status) {
        return Result.success(appointmentService.list(currentPatientId(), status));
    }

    @PostMapping("/{id}/cancel")
    @ApiOperation("取消预约（回补号源）")
    public Result<String> cancel(@PathVariable Long id) {
        appointmentService.cancel(id, currentPatientId());
        return Result.success();
    }

    private Long currentPatientId() {
        Long patientId = BaseContext.getCurrentId();
        if (patientId == null) {
            throw new BaseException("未获取到当前登录患者");
        }
        return patientId;
    }

}
