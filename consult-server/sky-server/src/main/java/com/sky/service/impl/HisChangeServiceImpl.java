package com.sky.service.impl;

import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.constant.MessageConstant;
import com.sky.dto.HisChangePageQueryDTO;
import com.sky.entity.Doctor;
import com.sky.entity.HisScheduleChange;
import com.sky.exception.BaseException;
import com.sky.mapper.DoctorMapper;
import com.sky.mapper.HisScheduleChangeMapper;
import com.sky.result.PageResult;
import com.sky.service.HisChangeService;
import com.sky.vo.HisChangeVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

/**
 * HIS 排班变动业务实现
 */
@Service
@Slf4j
public class HisChangeServiceImpl implements HisChangeService {

    @Autowired
    private HisScheduleChangeMapper hisScheduleChangeMapper;

    @Autowired
    private DoctorMapper doctorMapper;

    @Override
    public List<HisChangeVO> list(LocalDate workDate, Long doctorId, Long departmentId, String changeType) {
        return hisScheduleChangeMapper.list(workDate, doctorId, departmentId, changeType);
    }

    @Override
    public PageResult page(HisChangePageQueryDTO hisChangePageQueryDTO) {
        PageHelper.startPage(hisChangePageQueryDTO.getPage(), hisChangePageQueryDTO.getPageSize());
        Page<HisChangeVO> page = hisScheduleChangeMapper.pageQuery(hisChangePageQueryDTO);
        return new PageResult(page.getTotal(), page.getResult());
    }

    @Override
    public void save(HisScheduleChange hisScheduleChange) {
        if (hisScheduleChange.getDoctorId() == null) {
            throw new BaseException("医生不能为空");
        }
        Doctor doctor = doctorMapper.getById(hisScheduleChange.getDoctorId());
        if (doctor == null) {
            throw new BaseException(MessageConstant.DOCTOR_NOT_FOUND);
        }
        if (hisScheduleChange.getDepartmentId() == null) {
            hisScheduleChange.setDepartmentId(doctor.getDepartmentId());
        }
        if (hisScheduleChange.getChangeType() == null) {
            hisScheduleChange.setChangeType("stop");
        }
        if (!"stop".equals(hisScheduleChange.getChangeType()) && !"add".equals(hisScheduleChange.getChangeType())) {
            throw new BaseException("变动类型只能是 stop 或 add");
        }
        if (hisScheduleChange.getWorkDate() == null) {
            throw new BaseException("变动日期不能为空");
        }
        hisScheduleChangeMapper.insert(hisScheduleChange);
        log.info("新增 HIS 变动记录成功，id={}，type={}，doctorId={}",
                hisScheduleChange.getId(), hisScheduleChange.getChangeType(), hisScheduleChange.getDoctorId());
    }

    @Override
    public void update(HisScheduleChange hisScheduleChange) {
        if (hisScheduleChange.getId() == null) {
            throw new BaseException("变动记录 id 不能为空");
        }
        if (hisScheduleChangeMapper.getById(hisScheduleChange.getId()) == null) {
            throw new BaseException("HIS 变动记录不存在");
        }
        hisScheduleChangeMapper.update(hisScheduleChange);
    }

    @Override
    public void deleteById(Long id) {
        if (hisScheduleChangeMapper.getById(id) == null) {
            throw new BaseException("HIS 变动记录不存在");
        }
        hisScheduleChangeMapper.deleteById(id);
    }

}
