package com.sky.controller.admin;

import com.sky.entity.Department;
import com.sky.result.Result;
import com.sky.service.DepartmentService;
import com.sky.service.DoctorService;
import com.sky.vo.DoctorVO;
import com.sky.vo.OptionVO;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

/**
 * 管理端 - 下拉选项接口
 * <p>
 * **故意不加 {@code @RequireAdmin}**：排班号源 / HIS 停诊 / 工作台这三个页面医生也要用，
 * 它们都需要「医生、科室」下拉。之前它们直接调 /admin/doctor、/admin/department，
 * 医生登录后会拿到 403 并在页面上弹「该功能仅管理员可用」，同时医生姓名全变成「医生#7」。
 * <p>
 * 这里只返回下拉与回显需要的字段（id、名称、所属科室），
 * 不含简介/擅长/头像/状态等管理字段，所以对医生开放没有副作用。
 */
@RestController
@RequestMapping("/admin/option")
@Slf4j
@Api(tags = "管理端-下拉选项接口")
public class OptionController {

    @Autowired
    private DoctorService doctorService;

    @Autowired
    private DepartmentService departmentService;

    /**
     * 医生下拉选项（启用中的医生）
     */
    @GetMapping("/doctors")
    @ApiOperation("医生下拉选项（任何员工角色可用）")
    public Result<List<OptionVO>> doctors() {
        List<DoctorVO> doctors = doctorService.list(null, null, 1);
        List<OptionVO> result = new ArrayList<>();
        if (doctors != null) {
            for (DoctorVO d : doctors) {
                result.add(OptionVO.builder()
                        .id(d.getId())
                        .name(d.getName())
                        .departmentId(d.getDepartmentId())
                        .departmentName(d.getDepartmentName())
                        .build());
            }
        }
        return Result.success(result);
    }

    /**
     * 科室下拉选项（启用中的科室）
     */
    @GetMapping("/departments")
    @ApiOperation("科室下拉选项（任何员工角色可用）")
    public Result<List<OptionVO>> departments() {
        List<Department> departments = departmentService.list(null, 1);
        List<OptionVO> result = new ArrayList<>();
        if (departments != null) {
            for (Department d : departments) {
                result.add(OptionVO.builder().id(d.getId()).name(d.getName()).build());
            }
        }
        return Result.success(result);
    }

}
