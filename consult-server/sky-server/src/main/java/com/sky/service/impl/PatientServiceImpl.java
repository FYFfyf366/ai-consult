package com.sky.service.impl;

import com.sky.constant.MessageConstant;
import com.sky.dto.PatientLoginDTO;
import com.sky.dto.PatientProfileDTO;
import com.sky.dto.PatientRegisterDTO;
import com.sky.entity.Patient;
import com.sky.exception.AccountNotFoundException;
import com.sky.exception.BaseException;
import com.sky.exception.PasswordErrorException;
import com.sky.mapper.PatientMapper;
import com.sky.service.PatientService;
import com.sky.utils.Md5Util;
import com.sky.vo.InternalPatientVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.Period;

/**
 * 患者相关业务实现
 */
@Service
@Slf4j
public class PatientServiceImpl implements PatientService {

    @Autowired
    private PatientMapper patientMapper;

    @Override
    public Patient login(PatientLoginDTO patientLoginDTO) {
        Patient patient = patientMapper.getByPhone(patientLoginDTO.getPhone());
        if (patient == null) {
            throw new AccountNotFoundException(MessageConstant.ACCOUNT_NOT_FOUND);
        }
        if (!Md5Util.matches(patientLoginDTO.getPassword(), patient.getPassword())) {
            throw new PasswordErrorException(MessageConstant.PASSWORD_ERROR);
        }
        patient.setPassword(null);
        log.info("患者登录成功，id={}", patient.getId());
        return patient;
    }

    @Override
    public Patient register(PatientRegisterDTO dto) {
        if (!StringUtils.hasText(dto.getPhone()) || !StringUtils.hasText(dto.getPassword())) {
            throw new BaseException("手机号与密码不能为空");
        }
        if (patientMapper.getByPhone(dto.getPhone()) != null) {
            throw new BaseException("该手机号已注册");
        }
        Patient patient = Patient.builder()
                .phone(dto.getPhone())
                .password(Md5Util.hashPassword(dto.getPassword()))
                .name(StringUtils.hasText(dto.getName()) ? dto.getName() : "患者" + dto.getPhone().substring(Math.max(0, dto.getPhone().length() - 4)))
                .gender(dto.getGender())
                .birthDate(dto.getBirthDate())
                .idCard(dto.getIdCard())
                .allergyHistory(dto.getAllergyHistory())
                .pastHistory(dto.getPastHistory())
                .emergencyName(dto.getEmergencyName())
                .emergencyPhone(dto.getEmergencyPhone())
                .build();
        patientMapper.insert(patient);
        log.info("患者注册成功，id={}，phone={}", patient.getId(), patient.getPhone());
        patient.setPassword(null);
        return patient;
    }

    @Override
    public Patient getById(Long id) {
        Patient patient = patientMapper.getById(id);
        if (patient == null) {
            throw new AccountNotFoundException(MessageConstant.PATIENT_NOT_FOUND);
        }
        patient.setPassword(null);
        return patient;
    }

    @Override
    public Patient updateProfile(Long patientId, PatientProfileDTO dto) {
        Patient patient = patientMapper.getById(patientId);
        if (patient == null) {
            throw new AccountNotFoundException(MessageConstant.PATIENT_NOT_FOUND);
        }

        Patient update = Patient.builder()
                .id(patientId)
                .name(dto.getName())
                .gender(dto.getGender())
                .birthDate(dto.getBirthDate())
                .idCard(dto.getIdCard())
                .allergyHistory(dto.getAllergyHistory())
                .pastHistory(dto.getPastHistory())
                .emergencyName(dto.getEmergencyName())
                .emergencyPhone(dto.getEmergencyPhone())
                .build();
        patientMapper.update(update);
        // 二次查询必须判空：极端情况（并发删除）下不能直接对 null 调方法
        Patient result = patientMapper.getById(patientId);
        if (result == null) {
            throw new BaseException(MessageConstant.PATIENT_NOT_FOUND);
        }
        result.setPassword(null);
        return result;
    }

    @Override
    public InternalPatientVO getProfileForAgent(Long patientId) {
        Patient patient = patientMapper.getById(patientId);
        if (patient == null) {
            throw new AccountNotFoundException(MessageConstant.PATIENT_NOT_FOUND);
        }
        Integer age = null;
        if (patient.getBirthDate() != null) {
            age = Period.between(patient.getBirthDate(), LocalDate.now()).getYears();
        }
        return InternalPatientVO.builder()
                .id(patient.getId())
                .name(patient.getName())
                .gender(patient.getGender())
                .age(age)
                .allergyHistory(patient.getAllergyHistory())
                .pastHistory(patient.getPastHistory())
                .build();
    }

}
