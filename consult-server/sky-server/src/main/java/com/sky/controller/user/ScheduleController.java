package com.sky.controller.user;

import com.sky.constant.StatusConstant;
import com.sky.result.Result;
import com.sky.service.HisChangeService;
import com.sky.service.ScheduleService;
import com.sky.vo.HisChangeVO;
import com.sky.vo.ScheduleVO;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 患者端 - 公开的排班与 HIS 变动查询接口
 */
@RestController("userScheduleController")
@RequestMapping("/user")
@Slf4j
@Api(tags = "患者端-排班与停诊接口")
public class ScheduleController {

    @Autowired
    private ScheduleService scheduleService;

    @Autowired
    private HisChangeService hisChangeService;

    @GetMapping("/schedule/list")
    @ApiOperation("查询排班与剩余号源")
    public Result<List<ScheduleVO>> list(@RequestParam(required = false) Long doctorId,
                                         @RequestParam(required = false) Long departmentId,
                                         @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate date,
                                         @RequestParam(required = false) String shift) {
        return Result.success(scheduleService.list(doctorId, departmentId, date, shift, StatusConstant.ENABLE));
    }

    @GetMapping("/his-change/list")
    @ApiOperation("查询当日停诊/加号")
    public Result<List<HisChangeVO>> hisChangeList(@RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate date,
                                                  @RequestParam(required = false) Long doctorId,
                                                  @RequestParam(required = false) Long departmentId) {
        return Result.success(hisChangeService.list(date, doctorId, departmentId, null));
    }

}
