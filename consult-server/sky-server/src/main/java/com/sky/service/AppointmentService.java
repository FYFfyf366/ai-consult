package com.sky.service;

import com.sky.dto.AppointmentCreateDTO;
import com.sky.dto.AppointmentPageQueryDTO;
import com.sky.dto.InternalAppointmentDTO;
import com.sky.result.PageResult;
import com.sky.vo.AppointmentCreateVO;
import com.sky.vo.AppointmentVO;

import java.util.List;

/**
 * 预约业务
 */
public interface AppointmentService {

    /**
     * 患者端创建预约（乐观扣减号源）
     */
    AppointmentCreateVO create(AppointmentCreateDTO dto, Long patientId);

    /**
     * Agent 内部创建预约
     */
    AppointmentCreateVO createForAgent(InternalAppointmentDTO dto);

    List<AppointmentVO> list(Long patientId, String status);

    /**
     * 取消预约并回补号源
     */
    void cancel(Long id, Long patientId);

    /**
     * 管理端预约分页查询
     */
    PageResult page(AppointmentPageQueryDTO appointmentPageQueryDTO);

}
