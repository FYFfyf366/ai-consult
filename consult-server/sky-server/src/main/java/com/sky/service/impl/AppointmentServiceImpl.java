package com.sky.service.impl;

import com.sky.constant.InternalConstant;
import com.sky.constant.MessageConstant;
import com.sky.dto.AppointmentCreateDTO;
import com.sky.dto.AppointmentPageQueryDTO;
import com.sky.dto.InternalAppointmentDTO;
import com.sky.entity.Appointment;
import com.sky.entity.Doctor;
import com.sky.entity.DoctorSchedule;
import com.sky.exception.AppointmentBusinessException;
import com.sky.exception.BaseException;
import com.sky.mapper.AppointmentMapper;
import com.sky.mapper.DoctorMapper;
import com.sky.mapper.DoctorScheduleMapper;
import com.sky.service.AppointmentService;
import com.sky.vo.AppointmentCreateVO;
import com.sky.vo.AppointmentVO;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.result.PageResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * 预约业务实现
 * 号源扣减使用 UPDATE ... WHERE remaining_quota > 0 的乐观扣减，失败即号源不足
 */
@Service
@Slf4j
public class AppointmentServiceImpl implements AppointmentService {

    private static final DateTimeFormatter NO_DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd");

    /** 预约单号中随机段的长度（appointment_no 为 varchar(32)：2 + 8 + 12 = 22 位） */
    private static final int NO_RANDOM_LENGTH = 12;

    @Autowired
    private AppointmentMapper appointmentMapper;

    @Autowired
    private DoctorScheduleMapper doctorScheduleMapper;

    @Autowired
    private DoctorMapper doctorMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AppointmentCreateVO create(AppointmentCreateDTO dto, Long patientId) {
        if (patientId == null) {
            throw new BaseException(MessageConstant.USER_NOT_LOGIN);
        }
        return doCreate(patientId, dto.getScheduleId(), dto.getDoctorId(), dto.getDepartmentId(),
                dto.getDate(), dto.getShift(), dto.getSessionKey());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AppointmentCreateVO createForAgent(InternalAppointmentDTO dto) {
        if (dto.getPatientId() == null) {
            throw new BaseException("患者 id 不能为空");
        }
        return doCreate(dto.getPatientId(), dto.getScheduleId(), dto.getDoctorId(), dto.getDepartmentId(),
                dto.getDate(), dto.getShift(), dto.getSessionKey());
    }

    private AppointmentCreateVO doCreate(Long patientId, Long scheduleId, Long doctorId, Long departmentId,
                                         LocalDate date, String shift, String sessionKey) {
        if (scheduleId == null) {
            throw new BaseException("排班 id（scheduleId）不能为空");
        }
        DoctorSchedule schedule = doctorScheduleMapper.getById(scheduleId);
        if (schedule == null) {
            throw new BaseException(MessageConstant.SCHEDULE_NOT_FOUND);
        }
        if (schedule.getStatus() == null || schedule.getStatus() != 1) {
            throw new AppointmentBusinessException(MessageConstant.SCHEDULE_CLOSED);
        }
        // 过期排班不允许预约（提前给出比“号源不足”更友好的提示）
        if (schedule.getWorkDate() != null && schedule.getWorkDate().isBefore(LocalDate.now())) {
            throw new AppointmentBusinessException("该排班日期已过期，无法预约");
        }
        if (date != null && !date.equals(schedule.getWorkDate())) {
            throw new AppointmentBusinessException(MessageConstant.APPOINTMENT_DATE_INVALID);
        }
        if (shift != null && !shift.equals(schedule.getShift())) {
            throw new AppointmentBusinessException("班次与排班不一致");
        }
        Long finalDoctorId = schedule.getDoctorId();
        Long finalDepartmentId = schedule.getDepartmentId();
        if (doctorId != null && !doctorId.equals(finalDoctorId)) {
            throw new BaseException("医生与排班不匹配");
        }
        if (departmentId != null && !departmentId.equals(finalDepartmentId)) {
            throw new BaseException("科室与排班不匹配");
        }

        // 同一患者对同一排班只允许存在一条有效（booked）预约，避免无限占号
        int duplicated = appointmentMapper.countByPatientAndSchedule(patientId, schedule.getId(),
                InternalConstant.APPOINTMENT_BOOKED);
        if (duplicated > 0) {
            log.warn("重复预约被拒绝，patientId={}，scheduleId={}，已有有效预约={}", patientId, schedule.getId(), duplicated);
            throw new AppointmentBusinessException("您已预约该班次，请勿重复预约");
        }

        // 乐观扣减：affected rows = 0 说明号源已用完或被同时抢完
        int affected = doctorScheduleMapper.deductQuota(schedule.getId());
        if (affected <= 0) {
            log.warn("号源不足，scheduleId={}，patientId={}", scheduleId, patientId);
            throw new AppointmentBusinessException(MessageConstant.QUOTA_NOT_ENOUGH);
        }

        Appointment appointment = Appointment.builder()
                .appointmentNo(generateAppointmentNo())
                .patientId(patientId)
                .sessionKey(sessionKey)
                .doctorId(finalDoctorId)
                .departmentId(finalDepartmentId)
                .scheduleId(schedule.getId())
                .appointmentDate(schedule.getWorkDate())
                .shift(schedule.getShift())
                .status(InternalConstant.APPOINTMENT_BOOKED)
                .build();
        appointmentMapper.insert(appointment);
        log.info("预约创建成功，id={}，no={}，patientId={}，scheduleId={}",
                appointment.getId(), appointment.getAppointmentNo(), patientId, schedule.getId());

        Doctor doctor = doctorMapper.getById(finalDoctorId);
        return AppointmentCreateVO.builder()
                .id(appointment.getId())
                .appointmentNo(appointment.getAppointmentNo())
                .doctorId(finalDoctorId)
                .doctorName(doctor == null ? null : doctor.getName())
                .departmentId(finalDepartmentId)
                .appointmentDate(schedule.getWorkDate())
                .shift(schedule.getShift())
                .status(appointment.getStatus())
                .build();
    }

    @Override
    public List<AppointmentVO> list(Long patientId, String status) {
        if (patientId == null) {
            throw new BaseException(MessageConstant.USER_NOT_LOGIN);
        }
        return appointmentMapper.listByPatientId(patientId, status);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id, Long patientId) {
        if (patientId == null) {
            throw new BaseException(MessageConstant.USER_NOT_LOGIN);
        }
        AppointmentVO appointment = appointmentMapper.getVOById(id);
        if (appointment == null) {
            throw new BaseException(MessageConstant.APPOINTMENT_NOT_FOUND);
        }
        if (!Objects.equals(patientId, appointment.getPatientId())) {
            throw new BaseException("无权操作该预约");
        }
        if (!InternalConstant.APPOINTMENT_BOOKED.equals(appointment.getStatus())) {
            throw new AppointmentBusinessException(MessageConstant.APPOINTMENT_CANNOT_CANCEL);
        }
        // 条件更新：并发取消时只有一个线程能拿到 affected == 1，只有它才允许回补号源
        int affected = appointmentMapper.updateStatusIfCurrent(id,
                InternalConstant.APPOINTMENT_CANCELLED, InternalConstant.APPOINTMENT_BOOKED);
        if (affected != 1) {
            log.warn("预约取消被并发请求抢占或状态已变更，id={}，patientId={}", id, patientId);
            throw new AppointmentBusinessException(MessageConstant.APPOINTMENT_CANNOT_CANCEL);
        }
        if (appointment.getScheduleId() != null) {
            doctorScheduleMapper.restoreQuota(appointment.getScheduleId());
        }
        log.info("预约取消成功，id={}，患者={}，已回补号源", id, appointment.getPatientId());
    }

    @Override
    public PageResult page(AppointmentPageQueryDTO appointmentPageQueryDTO) {
        PageHelper.startPage(appointmentPageQueryDTO.getPage(), appointmentPageQueryDTO.getPageSize());
        Page<AppointmentVO> page = (Page<AppointmentVO>) appointmentMapper.pageQuery(appointmentPageQueryDTO);
        return new PageResult(page.getTotal(), page.getResult());
    }

    /**
     * 预约单号：AP + yyyyMMdd + 12 位 UUID 片段（共 22 位，appointment_no 为 varchar(32)）
     * 用 UUID 替代原来的“毫秒取模 + 2 位随机数”，避免高并发下碰撞
     */
    private String generateAppointmentNo() {
        String random = UUID.randomUUID().toString().replace("-", "")
                .substring(0, NO_RANDOM_LENGTH).toUpperCase();
        return "AP" + LocalDate.now().format(NO_DATE_FORMATTER) + random;
    }

}
