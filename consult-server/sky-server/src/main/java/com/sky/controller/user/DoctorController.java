package com.sky.controller.user;

import com.sky.constant.StatusConstant;
import com.sky.result.Result;
import com.sky.service.DoctorService;
import com.sky.vo.DoctorVO;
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
 * 患者端 - 公开的医生信息接口
 */
@RestController("userDoctorController")
@RequestMapping("/user/doctor")
@Slf4j
@Api(tags = "患者端-医生接口")
public class DoctorController {

    @Autowired
    private DoctorService doctorService;

    @GetMapping("/list")
    @ApiOperation("按科室查询医生")
    public Result<List<DoctorVO>> list(@RequestParam(required = false) Long departmentId,
                                       @RequestParam(required = false) String keyword) {
        return Result.success(doctorService.list(departmentId, keyword, StatusConstant.ENABLE));
    }

}
