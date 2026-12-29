package com.sky.controller.admin;

import com.sky.annotation.RequireAdmin;
import com.sky.dto.DoctorPageQueryDTO;
import com.sky.entity.Doctor;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.service.DoctorService;
import com.sky.vo.DoctorVO;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端 - 医生接口（仅管理员可操作）
 */
@RestController
@RequireAdmin
@RequestMapping("/admin/doctor")
@Slf4j
@Api(tags = "管理端-医生接口")
public class DoctorController {

    @Autowired
    private DoctorService doctorService;

    @GetMapping
    @ApiOperation("查询医生列表")
    public Result<List<DoctorVO>> list(@RequestParam(required = false) Long departmentId,
                                       @RequestParam(required = false) String keyword,
                                       @RequestParam(required = false) Integer status) {
        return Result.success(doctorService.list(departmentId, keyword, status));
    }

    @GetMapping("/page")
    @ApiOperation("医生分页查询")
    public Result<PageResult> page(DoctorPageQueryDTO doctorPageQueryDTO) {
        return Result.success(doctorService.page(doctorPageQueryDTO));
    }

    @PostMapping
    @ApiOperation("新增医生")
    public Result<String> save(@RequestBody Doctor doctor) {
        doctorService.save(doctor);
        return Result.success();
    }

    @PutMapping
    @ApiOperation("修改医生")
    public Result<String> update(@RequestBody Doctor doctor) {
        doctorService.update(doctor);
        return Result.success();
    }

    @DeleteMapping
    @ApiOperation("删除医生")
    public Result<String> delete(Long id) {
        doctorService.deleteById(id);
        return Result.success();
    }

}
