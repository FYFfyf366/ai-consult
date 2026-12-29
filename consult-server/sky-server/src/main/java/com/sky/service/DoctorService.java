package com.sky.service;

import com.sky.dto.DoctorPageQueryDTO;
import com.sky.entity.Doctor;
import com.sky.result.PageResult;
import com.sky.vo.DoctorVO;

import java.util.List;

/**
 * 医生业务
 */
public interface DoctorService {

    List<DoctorVO> list(Long departmentId, String keyword, Integer status);

    PageResult page(DoctorPageQueryDTO doctorPageQueryDTO);

    void save(Doctor doctor);

    void update(Doctor doctor);

    void deleteById(Long id);

    Doctor getById(Long id);

}
