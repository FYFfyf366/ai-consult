package com.sky.controller.admin;

import com.sky.dto.HisChangePageQueryDTO;
import com.sky.entity.HisScheduleChange;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.service.HisChangeService;
import com.sky.vo.HisChangeVO;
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
 * 管理端 - HIS 排班变动（停诊/加号）接口
 * <p>
 * 报停诊/加号是医生的日常动作，因此不做管理员限制。
 */
@RestController
@RequestMapping("/admin/his-change")
@Slf4j
@Api(tags = "管理端-HIS变动接口")
public class HisChangeController {

    @Autowired
    private HisChangeService hisChangeService;

    @GetMapping
    @ApiOperation("查询变动记录")
    public Result<List<HisChangeVO>> list(@RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate date,
                                          @RequestParam(required = false) Long doctorId,
                                          @RequestParam(required = false) Long departmentId,
                                          @RequestParam(required = false) String changeType) {
        return Result.success(hisChangeService.list(date, doctorId, departmentId, changeType));
    }

    @GetMapping("/page")
    @ApiOperation("变动记录分页查询")
    public Result<PageResult> page(HisChangePageQueryDTO hisChangePageQueryDTO) {
        return Result.success(hisChangeService.page(hisChangePageQueryDTO));
    }

    @PostMapping
    @ApiOperation("新增变动记录")
    public Result<String> save(@RequestBody HisScheduleChange hisScheduleChange) {
        hisChangeService.save(hisScheduleChange);
        return Result.success();
    }

    @PutMapping
    @ApiOperation("修改变动记录")
    public Result<String> update(@RequestBody HisScheduleChange hisScheduleChange) {
        hisChangeService.update(hisScheduleChange);
        return Result.success();
    }

    @DeleteMapping
    @ApiOperation("删除变动记录")
    public Result<String> delete(Long id) {
        hisChangeService.deleteById(id);
        return Result.success();
    }

}
