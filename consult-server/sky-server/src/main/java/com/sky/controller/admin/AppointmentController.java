package com.sky.controller.admin;

import com.sky.dto.AppointmentPageQueryDTO;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.service.AppointmentService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端 - 预约管理接口（工作台预约量统计、预约查询）
 * <p>
 * 医生角色也可以看预约列表（工作台与「我的出诊」都需要），因此不做管理员限制。
 */
@RestController("adminAppointmentController")
@RequestMapping("/admin/appointment")
@Slf4j
@Api(tags = "管理端-预约管理接口")
public class AppointmentController {

    @Autowired
    private AppointmentService appointmentService;

    @GetMapping("/page")
    @ApiOperation("预约分页查询")
    public Result<PageResult> page(AppointmentPageQueryDTO appointmentPageQueryDTO) {
        return Result.success(appointmentService.page(appointmentPageQueryDTO));
    }

}
