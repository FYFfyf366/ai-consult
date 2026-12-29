package com.sky.controller.user;

import com.sky.constant.StatusConstant;
import com.sky.entity.Department;
import com.sky.result.Result;
import com.sky.service.DepartmentService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 患者端 - 公开的科室信息接口
 */
@RestController("userDepartmentController")
@RequestMapping("/user/department")
@Slf4j
@Api(tags = "患者端-科室接口")
public class DepartmentController {

    @Autowired
    private DepartmentService departmentService;

    @GetMapping("/list")
    @ApiOperation("查询启用中的科室列表")
    public Result<List<Department>> list(@RequestParam(required = false) String keyword) {
        return Result.success(departmentService.list(keyword, StatusConstant.ENABLE));
    }

}
