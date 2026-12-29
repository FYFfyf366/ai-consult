package com.sky.service;

import com.sky.dto.ScheduleBatchDTO;
import com.sky.dto.SchedulePageQueryDTO;
import com.sky.entity.DoctorSchedule;
import com.sky.result.PageResult;
import com.sky.vo.ScheduleVO;

import java.time.LocalDate;
import java.util.List;

/**
 * 排班 / 号源业务
 */
public interface ScheduleService {

    List<ScheduleVO> list(Long doctorId, Long departmentId, LocalDate date, String shift, Integer status);

    PageResult page(SchedulePageQueryDTO schedulePageQueryDTO);

    void save(DoctorSchedule doctorSchedule);

    void update(DoctorSchedule doctorSchedule);

    void deleteById(Long id);

    /**
     * 按日期区间批量生成号源，返回生成的排班条数
     */
    int batchGenerate(ScheduleBatchDTO scheduleBatchDTO);

}
