package com.sky.controller.user;

import com.sky.constant.JwtClaimsConstant;
import com.sky.context.BaseContext;
import com.sky.dto.PatientLoginDTO;
import com.sky.dto.PatientProfileDTO;
import com.sky.dto.PatientRegisterDTO;
import com.sky.entity.Patient;
import com.sky.exception.BaseException;
import com.sky.properties.JwtProperties;
import com.sky.result.Result;
import com.sky.service.AuditService;
import com.sky.service.PatientService;
import com.sky.utils.JwtUtil;
import com.sky.vo.PatientLoginVO;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * 患者端 - 患者账号接口
 */
@RestController
@RequestMapping("/user/patient")
@Slf4j
@Api(tags = "患者端-账号接口")
public class PatientController {

    @Autowired
    private PatientService patientService;

    @Autowired
    private AuditService auditService;

    @Autowired
    private JwtProperties jwtProperties;

    @PostMapping("/login")
    @ApiOperation("患者登录（手机号+密码）")
    public Result<PatientLoginVO> login(@RequestBody PatientLoginDTO patientLoginDTO) {
        if (patientLoginDTO == null || patientLoginDTO.getPhone() == null || patientLoginDTO.getPhone().trim().isEmpty()
                || patientLoginDTO.getPassword() == null || patientLoginDTO.getPassword().isEmpty()) {
            throw new BaseException("手机号与密码不能为空");
        }
        Patient patient = patientService.login(patientLoginDTO);

        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtClaimsConstant.PATIENT_ID, patient.getId());
        String token = JwtUtil.createJWT(jwtProperties.getUserSecretKey(), jwtProperties.getUserTtl(), claims);

        PatientLoginVO vo = PatientLoginVO.builder()
                .id(patient.getId())
                .name(patient.getName())
                .phone(patient.getPhone())
                .token(token)
                .build();
        return Result.success(vo);
    }

    @PostMapping("/register")
    @ApiOperation("患者注册")
    public Result<PatientLoginVO> register(@RequestBody PatientRegisterDTO patientRegisterDTO) {
        Patient patient = patientService.register(patientRegisterDTO);
        // 注册后直接下发令牌，方便前端跳转
        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtClaimsConstant.PATIENT_ID, patient.getId());
        String token = JwtUtil.createJWT(jwtProperties.getUserSecretKey(), jwtProperties.getUserTtl(), claims);
        PatientLoginVO vo = PatientLoginVO.builder()
                .id(patient.getId())
                .name(patient.getName())
                .phone(patient.getPhone())
                .token(token)
                .build();
        return Result.success(vo);
    }

    @GetMapping("/me")
    @ApiOperation("查询当前患者信息")
    public Result<Patient> me() {
        Long patientId = BaseContext.getCurrentId();
        if (patientId == null) {
            throw new BaseException("未获取到当前登录患者");
        }
        return Result.success(patientService.getById(patientId));
    }

    @PutMapping("/profile")
    @ApiOperation("修改当前患者资料")
    public Result<Patient> updateProfile(@RequestBody PatientProfileDTO patientProfileDTO) {
        Long patientId = BaseContext.getCurrentId();
        if (patientId == null) {
            throw new BaseException("未获取到当前登录患者");
        }
        return Result.success(patientService.updateProfile(patientId, patientProfileDTO));
    }

}
