package com.sky.controller.admin;

import com.sky.dto.ScheduleBatchDTO;
import com.sky.dto.SchedulePageQueryDTO;
import com.sky.entity.DoctorSchedule;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.service.ScheduleService;
import com.sky.vo.ScheduleVO;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 管理端 - 排班/号源接口
 * <p>
 * 医生角色要维护自己的出诊号源，因此不做管理员限制。
 */
@RestController
@RequestMapping("/admin/schedule")
@Slf4j
@Api(tags = "管理端-排班号源接口")
public class ScheduleController {

    @Autowired
    private ScheduleService scheduleService;

    @GetMapping
    @ApiOperation("查询排班列表")
    public Result<List<ScheduleVO>> list(@RequestParam(required = false) Long doctorId,
                                         @RequestParam(required = false) Long departmentId,
                                         @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate date,
                                         @RequestParam(required = false) String shift,
                                         @RequestParam(required = false) Integer status) {
        return Result.success(scheduleService.list(doctorId, departmentId, date, shift, status));
    }

    @GetMapping("/page")
    @ApiOperation("排班分页查询")
    public Result<PageResult> page(SchedulePageQueryDTO schedulePageQueryDTO) {
        return Result.success(scheduleService.page(schedulePageQueryDTO));
    }

    @PostMapping
    @ApiOperation("新增排班")
    public Result<String> save(@RequestBody DoctorSchedule doctorSchedule) {
        scheduleService.save(doctorSchedule);
        return Result.success();
    }

    @PutMapping
    @ApiOperation("修改排班/余号")
    public Result<String> update(@RequestBody DoctorSchedule doctorSchedule) {
        scheduleService.update(doctorSchedule);
        return Result.success();
    }

    @DeleteMapping
    @ApiOperation("删除排班")
    public Result<String> delete(Long id) {
        scheduleService.deleteById(id);
        return Result.success();
    }

    @PostMapping("/batch")
    @ApiOperation("按日期批量生成号源")
    public Result<Integer> batch(@RequestBody ScheduleBatchDTO scheduleBatchDTO) {
        return Result.success(scheduleService.batchGenerate(scheduleBatchDTO));
    }

}
