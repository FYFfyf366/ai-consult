package com.sky.controller.admin;

import com.sky.annotation.RequireAdmin;
import com.sky.entity.Department;
import com.sky.dto.DepartmentPageQueryDTO;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.service.DepartmentService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端 - 科室接口（仅管理员可操作）
 */
@RestController
@RequireAdmin
@RequestMapping("/admin/department")
@Slf4j
@Api(tags = "管理端-科室接口")
public class DepartmentController {

    @Autowired
    private DepartmentService departmentService;

    @GetMapping
    @ApiOperation("查询科室列表")
    public Result<List<Department>> list(@RequestParam(required = false) String keyword,
                                         @RequestParam(required = false) Integer status) {
        return Result.success(departmentService.list(keyword, status));
    }

    @GetMapping("/page")
    @ApiOperation("科室分页查询")
    public Result<PageResult> page(DepartmentPageQueryDTO departmentPageQueryDTO) {
        return Result.success(departmentService.page(departmentPageQueryDTO));
    }

    @PostMapping
    @ApiOperation("新增科室")
    public Result<String> save(@RequestBody Department department) {
        departmentService.save(department);
        return Result.success();
    }

    @PutMapping
    @ApiOperation("修改科室")
    public Result<String> update(@RequestBody Department department) {
        departmentService.update(department);
        return Result.success();
    }

    @DeleteMapping
    @ApiOperation("删除科室")
    public Result<String> delete(Long id) {
        departmentService.deleteById(id);
        return Result.success();
    }

    @PostMapping("/status/{id}")
    @ApiOperation("启用/停用科室")
    public Result<String> updateStatus(@PathVariable Long id, @RequestParam Integer status) {
        departmentService.updateStatus(id, status);
        return Result.success();
    }

}
