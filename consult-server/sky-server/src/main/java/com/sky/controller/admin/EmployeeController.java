package com.sky.controller.admin;

import com.sky.constant.JwtClaimsConstant;
import com.sky.dto.EmployeeLoginDTO;
import com.sky.entity.Employee;
import com.sky.exception.BaseException;
import com.sky.properties.JwtProperties;
import com.sky.result.Result;
import com.sky.service.EmployeeService;
import com.sky.utils.JwtUtil;
import com.sky.vo.EmployeeLoginVO;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.sky.context.BaseContext;

import java.util.HashMap;
import java.util.Map;

/**
 * 管理端 - 员工（管理员/医生账号）接口
 */
@RestController
@RequestMapping("/admin/employee")
@Slf4j
@Api(tags = "管理端-员工接口")
public class EmployeeController {

    @Autowired
    private EmployeeService employeeService;

    @Autowired
    private JwtProperties jwtProperties;

    /**
     * 员工登录
     */
    @PostMapping("/login")
    @ApiOperation("员工登录")
    public Result<EmployeeLoginVO> login(@RequestBody EmployeeLoginDTO employeeLoginDTO) {
        if (employeeLoginDTO == null
                || employeeLoginDTO.getUsername() == null || employeeLoginDTO.getUsername().trim().isEmpty()
                || employeeLoginDTO.getPassword() == null || employeeLoginDTO.getPassword().isEmpty()) {
            throw new BaseException("用户名与密码不能为空");
        }
        log.info("员工登录：username={}", employeeLoginDTO.getUsername());
        Employee employee = employeeService.login(employeeLoginDTO);

        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtClaimsConstant.EMP_ID, employee.getId());
        // 角色写入 claim：管理端 @RequireAdmin 接口据此做最小权限校验
        claims.put(JwtClaimsConstant.ROLE, employee.getRole());
        String token = JwtUtil.createJWT(jwtProperties.getAdminSecretKey(), jwtProperties.getAdminTtl(), claims);

        EmployeeLoginVO vo = EmployeeLoginVO.builder()
                .id(employee.getId())
                .name(employee.getName())
                .username(employee.getUsername())
                .role(employee.getRole())
                .token(token)
                .build();
        return Result.success(vo);
    }

    /**
     * 退出登录：JWT 无状态，前端删除本地 token 即可
     */
    @PostMapping("/logout")
    @ApiOperation("员工退出")
    public Result<String> logout() {
        return Result.success("退出成功");
    }

    /**
     * 查询当前登录员工信息
     */
    @GetMapping("/me")
    @ApiOperation("查询当前员工信息")
    public Result<Employee> me() {
        Long id = BaseContext.getCurrentId();
        if (id == null) {
            throw new BaseException("未获取到当前登录员工");
        }
        return Result.success(employeeService.getById(id));
    }

}
