package com.sky.service.impl;

import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.constant.MessageConstant;
import com.sky.dto.DoctorPageQueryDTO;
import com.sky.entity.Department;
import com.sky.entity.Doctor;
import com.sky.exception.BaseException;
import com.sky.exception.DeletionNotAllowedException;
import com.sky.mapper.DepartmentMapper;
import com.sky.mapper.DoctorMapper;
import com.sky.mapper.DoctorScheduleMapper;
import com.sky.result.PageResult;
import com.sky.service.DoctorService;
import com.sky.utils.SqlUtil;
import com.sky.vo.DoctorVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 医生业务实现
 */
@Service
@Slf4j
public class DoctorServiceImpl implements DoctorService {

    @Autowired
    private DoctorMapper doctorMapper;

    @Autowired
    private DepartmentMapper departmentMapper;

    @Autowired
    private DoctorScheduleMapper doctorScheduleMapper;

    @Override
    public List<DoctorVO> list(Long departmentId, String keyword, Integer status) {
        // LIKE 通配符转义（% _ !），与 mapper 中的 escape '!' 配合
        return doctorMapper.list(departmentId, SqlUtil.escapeLike(keyword), status);
    }

    @Override
    public PageResult page(DoctorPageQueryDTO doctorPageQueryDTO) {
        doctorPageQueryDTO.setName(SqlUtil.escapeLike(doctorPageQueryDTO.getName()));
        PageHelper.startPage(doctorPageQueryDTO.getPage(), doctorPageQueryDTO.getPageSize());
        Page<DoctorVO> page = doctorMapper.pageQuery(doctorPageQueryDTO);
        return new PageResult(page.getTotal(), page.getResult());
    }

    @Override
    public void save(Doctor doctor) {
        if (!StringUtils.hasText(doctor.getName())) {
            throw new BaseException("医生姓名不能为空");
        }
        checkDepartment(doctor.getDepartmentId());
        if (doctor.getStatus() == null) {
            doctor.setStatus(1);
        }
        doctorMapper.insert(doctor);
        log.info("新增医生成功，id={}，name={}", doctor.getId(), doctor.getName());
    }

    @Override
    public void update(Doctor doctor) {
        if (doctor.getId() == null) {
            throw new BaseException("医生 id 不能为空");
        }
        if (doctorMapper.getById(doctor.getId()) == null) {
            throw new BaseException(MessageConstant.DOCTOR_NOT_FOUND);
        }
        if (doctor.getDepartmentId() != null) {
            checkDepartment(doctor.getDepartmentId());
        }
        doctorMapper.update(doctor);
    }

    @Override
    public void deleteById(Long id) {
        if (doctorMapper.getById(id) == null) {
            throw new BaseException(MessageConstant.DOCTOR_NOT_FOUND);
        }
        if (doctorScheduleMapper.countByDoctorId(id) > 0) {
            throw new DeletionNotAllowedException(MessageConstant.DOCTOR_HAS_SCHEDULE);
        }
        doctorMapper.deleteById(id);
        log.info("删除医生成功，id={}", id);
    }

    @Override
    public Doctor getById(Long id) {
        Doctor doctor = doctorMapper.getById(id);
        if (doctor == null) {
            throw new BaseException(MessageConstant.DOCTOR_NOT_FOUND);
        }
        return doctor;
    }

    private void checkDepartment(Long departmentId) {
        if (departmentId == null) {
            throw new BaseException("所属科室不能为空");
        }
        Department department = departmentMapper.getById(departmentId);
        if (department == null) {
            throw new BaseException(MessageConstant.DEPARTMENT_NOT_FOUND);
        }
    }

}
