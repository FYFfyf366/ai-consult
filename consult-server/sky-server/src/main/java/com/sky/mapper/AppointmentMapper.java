package com.sky.mapper;

import com.sky.annotation.AutoFill;
import com.sky.dto.AppointmentPageQueryDTO;
import com.sky.entity.Appointment;
import com.sky.enumeration.OperationType;
import com.sky.vo.AppointmentVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 预约 Mapper
 */
@Mapper
public interface AppointmentMapper {

    @AutoFill(OperationType.INSERT)
    void insert(Appointment appointment);

    AppointmentVO getVOById(Long id);

    /**
     * 条件更新预约状态（CAS）：仅当数据库当前状态等于 expectedStatus 时才更新，返回受影响行数
     * 取消预约场景下 affected==1 的那一次调用才允许回补号源，避免并发重复回补导致超卖
     */
    int updateStatusIfCurrent(@Param("id") Long id,
                              @Param("status") String status,
                              @Param("expectedStatus") String expectedStatus);

    /**
     * 统计某患者在某排班下指定状态的预约数量（用于重复预约校验）
     */
    int countByPatientAndSchedule(@Param("patientId") Long patientId,
                                  @Param("scheduleId") Long scheduleId,
                                  @Param("status") String status);

    /**
     * 统计某排班下指定状态的预约数量（用于删除排班前的校验）
     */
    int countByScheduleIdAndStatus(@Param("scheduleId") Long scheduleId, @Param("status") String status);

    /**
     * 查询某患者预约列表
     */
    List<AppointmentVO> listByPatientId(@Param("patientId") Long patientId, @Param("status") String status);

    /**
     * 管理端预约分页查询（PageHelper）
     */
    List<AppointmentVO> pageQuery(AppointmentPageQueryDTO appointmentPageQueryDTO);

}
