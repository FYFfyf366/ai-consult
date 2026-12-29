package com.sky.service;

import com.sky.dto.HisChangePageQueryDTO;
import com.sky.entity.HisScheduleChange;
import com.sky.result.PageResult;
import com.sky.vo.HisChangeVO;

import java.time.LocalDate;
import java.util.List;

/**
 * HIS 排班变动业务
 */
public interface HisChangeService {

    List<HisChangeVO> list(LocalDate workDate, Long doctorId, Long departmentId, String changeType);

    PageResult page(HisChangePageQueryDTO hisChangePageQueryDTO);

    void save(HisScheduleChange hisScheduleChange);

    void update(HisScheduleChange hisScheduleChange);

    void deleteById(Long id);

}
