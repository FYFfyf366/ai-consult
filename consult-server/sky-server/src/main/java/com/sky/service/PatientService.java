package com.sky.service;

import com.sky.dto.PatientLoginDTO;
import com.sky.dto.PatientProfileDTO;
import com.sky.dto.PatientRegisterDTO;
import com.sky.entity.Patient;
import com.sky.vo.InternalPatientVO;

/**
 * 患者相关业务
 */
public interface PatientService {

    /**
     * 患者登录
     */
    Patient login(PatientLoginDTO patientLoginDTO);

    /**
     * 患者注册
     */
    Patient register(PatientRegisterDTO patientRegisterDTO);

    /**
     * 查询当前患者信息
     */
    Patient getById(Long id);

    /**
     * 修改当前患者资料
     */
    Patient updateProfile(Long patientId, PatientProfileDTO patientProfileDTO);

    /**
     * Agent 内部使用：患者档案（含年龄、过敏史、既往史）
     */
    InternalPatientVO getProfileForAgent(Long patientId);

}
