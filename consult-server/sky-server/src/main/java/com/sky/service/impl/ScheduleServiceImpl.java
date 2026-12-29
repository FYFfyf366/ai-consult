package com.sky.service.impl;

import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.constant.InternalConstant;
import com.sky.constant.MessageConstant;
import com.sky.dto.ScheduleBatchDTO;
import com.sky.dto.SchedulePageQueryDTO;
import com.sky.entity.Department;
import com.sky.entity.Doctor;
import com.sky.entity.DoctorSchedule;
import com.sky.exception.AppointmentBusinessException;
import com.sky.exception.BaseException;
import com.sky.mapper.AppointmentMapper;
import com.sky.mapper.DepartmentMapper;
import com.sky.mapper.DoctorMapper;
import com.sky.mapper.DoctorScheduleMapper;
import com.sky.result.PageResult;
import com.sky.service.ScheduleService;
import com.sky.vo.DoctorVO;
import com.sky.vo.ScheduleVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 排班 / 号源业务实现
 */
@Service
@Slf4j
public class ScheduleServiceImpl implements ScheduleService {

    /** 批量生成排班的最大日期跨度（天） */
    private static final long MAX_BATCH_DAYS = 60L;

    @Autowired
    private DoctorScheduleMapper doctorScheduleMapper;

    @Autowired
    private DoctorMapper doctorMapper;

    @Autowired
    private DepartmentMapper departmentMapper;

    @Autowired
    private AppointmentMapper appointmentMapper;

    @Override
    public List<ScheduleVO> list(Long doctorId, Long departmentId, LocalDate date, String shift, Integer status) {
        return doctorScheduleMapper.list(doctorId, departmentId, date, shift, status);
    }

    @Override
    public PageResult page(SchedulePageQueryDTO schedulePageQueryDTO) {
        PageHelper.startPage(schedulePageQueryDTO.getPage(), schedulePageQueryDTO.getPageSize());
        Page<ScheduleVO> page = doctorScheduleMapper.pageQuery(schedulePageQueryDTO);
        return new PageResult(page.getTotal(), page.getResult());
    }

    @Override
    public void save(DoctorSchedule doctorSchedule) {
        if (doctorSchedule.getDoctorId() == null) {
            throw new BaseException("医生不能为空");
        }
        Doctor doctor = doctorMapper.getById(doctorSchedule.getDoctorId());
        if (doctor == null) {
            throw new BaseException(MessageConstant.DOCTOR_NOT_FOUND);
        }
        if (doctorSchedule.getDepartmentId() == null) {
            doctorSchedule.setDepartmentId(doctor.getDepartmentId());
        }
        if (doctorSchedule.getWorkDate() == null || doctorSchedule.getShift() == null) {
            throw new BaseException("出诊日期与班次不能为空");
        }
        if (doctorSchedule.getTotalQuota() == null || doctorSchedule.getTotalQuota() <= 0) {
            throw new BaseException(MessageConstant.SCHEDULE_QUOTA_INVALID);
        }
        if (doctorSchedule.getRemainingQuota() == null) {
            doctorSchedule.setRemainingQuota(doctorSchedule.getTotalQuota());
        }
        if (doctorScheduleMapper.getByDoctorDateShift(doctorSchedule.getDoctorId(),
                doctorSchedule.getWorkDate(), doctorSchedule.getShift()) != null) {
            throw new BaseException(MessageConstant.SCHEDULE_EXISTS);
        }
        if (doctorSchedule.getStatus() == null) {
            doctorSchedule.setStatus(1);
        }
        doctorScheduleMapper.insert(doctorSchedule);
        log.info("新增排班成功，id={}，doctorId={}，date={}，shift={}",
                doctorSchedule.getId(), doctorSchedule.getDoctorId(), doctorSchedule.getWorkDate(), doctorSchedule.getShift());
    }

    @Override
    public void update(DoctorSchedule doctorSchedule) {
        if (doctorSchedule.getId() == null) {
            throw new BaseException("排班 id 不能为空");
        }
        DoctorSchedule exists = doctorScheduleMapper.getById(doctorSchedule.getId());
        if (exists == null) {
            throw new BaseException(MessageConstant.SCHEDULE_NOT_FOUND);
        }
        if (doctorSchedule.getTotalQuota() != null && doctorSchedule.getTotalQuota() <= 0) {
            throw new BaseException(MessageConstant.SCHEDULE_QUOTA_INVALID);
        }
        // 剩余号源不能大于总号源
        Integer total = doctorSchedule.getTotalQuota() == null ? exists.getTotalQuota() : doctorSchedule.getTotalQuota();
        Integer remaining = doctorSchedule.getRemainingQuota() == null ? exists.getRemainingQuota() : doctorSchedule.getRemainingQuota();
        if (remaining != null && total != null && remaining > total) {
            throw new BaseException("剩余号源不能大于总号源");
        }
        doctorScheduleMapper.update(doctorSchedule);
    }

    @Override
    public void deleteById(Long id) {
        if (doctorScheduleMapper.getById(id) == null) {
            throw new BaseException(MessageConstant.SCHEDULE_NOT_FOUND);
        }
        // 仍有未完成（booked）预约的排班不允许删除，避免患者预约记录失去对应的号源
        int booked = appointmentMapper.countByScheduleIdAndStatus(id, InternalConstant.APPOINTMENT_BOOKED);
        if (booked > 0) {
            log.warn("排班仍有未完成预约，禁止删除，scheduleId={}，未完成预约数={}", id, booked);
            throw new AppointmentBusinessException("该排班仍有未完成预约，无法删除");
        }
        doctorScheduleMapper.deleteById(id);
        log.info("删除排班成功，id={}", id);
    }

    /**
     * 批量生成号源：已存在的（医生+日期+班次）跳过，不会覆盖已有余号
     * <p>
     * 三点约束：
     * 1、日期跨度上限 60 天，避免一次请求生成过多数据；
     * 2、区间内已有排班一次性查出后在内存判重，不再逐条查库（消除 N+1）；
     * 3、同时生成上午/下午班时不允许共用同一段时间，忽略入参时间并记 warn 日志。
     */
    @Override
    @Transactional
    public int batchGenerate(ScheduleBatchDTO dto) {
        LocalDate start = dto.getStartDate() == null ? LocalDate.now() : dto.getStartDate();
        LocalDate end = dto.getEndDate() == null ? start.plusDays(6) : dto.getEndDate();
        if (end.isBefore(start)) {
            throw new BaseException("结束日期不能早于开始日期");
        }
        if (ChronoUnit.DAYS.between(start, end) > MAX_BATCH_DAYS) {
            throw new BaseException("批量生成区间不能超过 60 天");
        }
        int totalQuota = dto.getTotalQuota() == null || dto.getTotalQuota() <= 0 ? 20 : dto.getTotalQuota();

        // 确定要生成排班的医生范围
        List<DoctorVO> doctors;
        if (dto.getDoctorId() != null) {
            Doctor doctor = doctorMapper.getById(dto.getDoctorId());
            if (doctor == null) {
                throw new BaseException(MessageConstant.DOCTOR_NOT_FOUND);
            }
            Department department = departmentMapper.getById(doctor.getDepartmentId());
            doctors = java.util.Collections.singletonList(DoctorVO.builder()
                    .id(doctor.getId())
                    .departmentId(doctor.getDepartmentId())
                    .departmentName(department == null ? null : department.getName())
                    .build());
        } else {
            doctors = doctorMapper.list(dto.getDepartmentId(), null, 1);
        }
        if (doctors.isEmpty()) {
            throw new BaseException("没有可生成排班的医生");
        }

        String shift = dto.getShift();
        boolean both = shift == null || shift.trim().isEmpty();

        // 上午/下午各自的默认时间（both=true 时不允许共用同一时间）
        LocalTime amStart = LocalTime.of(8, 0);
        LocalTime amEnd = LocalTime.of(12, 0);
        LocalTime pmStart = LocalTime.of(13, 30);
        LocalTime pmEnd = LocalTime.of(17, 30);
        if (both) {
            if (dto.getStartTime() != null || dto.getEndTime() != null) {
                log.warn("批量生成同时包含上午与下午班，忽略入参 startTime={}、endTime={}，"
                                + "改用默认时间 am 08:00-12:00、pm 13:30-17:30",
                        dto.getStartTime(), dto.getEndTime());
            }
        } else if (dto.getStartTime() != null && dto.getEndTime() != null) {
            if (!dto.getEndTime().isAfter(dto.getStartTime())) {
                throw new BaseException("结束时间必须晚于开始时间");
            }
            if ("am".equals(shift)) {
                amStart = dto.getStartTime();
                amEnd = dto.getEndTime();
            } else {
                pmStart = dto.getStartTime();
                pmEnd = dto.getEndTime();
            }
        } else if (dto.getStartTime() != null || dto.getEndTime() != null) {
            log.warn("自定义起止时间需成对传入，本次仅传入部分（startTime={}、endTime={}），按默认时间生成",
                    dto.getStartTime(), dto.getEndTime());
        }

        // 一次性查出区间内已有排班，避免循环内逐条查询（N+1）
        Set<String> existedKeys = new HashSet<>();
        List<DoctorSchedule> existed = doctorScheduleMapper.listByDateRange(start, end);
        if (existed != null) {
            for (DoctorSchedule schedule : existed) {
                existedKeys.add(scheduleKey(schedule.getDoctorId(), schedule.getWorkDate(), schedule.getShift()));
            }
        }

        int generated = 0;
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            for (DoctorVO doctor : doctors) {
                if (both || "am".equals(shift)) {
                    generated += createIfAbsent(doctor, date, "am", amStart, amEnd, totalQuota, existedKeys);
                }
                if (both || "pm".equals(shift)) {
                    generated += createIfAbsent(doctor, date, "pm", pmStart, pmEnd, totalQuota, existedKeys);
                }
            }
        }
        log.info("批量生成排班完成，日期区间 {} ~ {}，生成条数={}", start, end, generated);
        return generated;
    }

    private int createIfAbsent(DoctorVO doctor, LocalDate date, String shift,
                               LocalTime startTime, LocalTime endTime, int totalQuota,
                               Set<String> existedKeys) {
        String key = scheduleKey(doctor.getId(), date, shift);
        if (existedKeys.contains(key)) {
            return 0;
        }
        DoctorSchedule schedule = DoctorSchedule.builder()
                .doctorId(doctor.getId())
                .departmentId(doctor.getDepartmentId())
                .workDate(date)
                .shift(shift)
                .startTime(startTime)
                .endTime(endTime)
                .totalQuota(totalQuota)
                .remainingQuota(totalQuota)
                .status(1)
                .build();
        doctorScheduleMapper.insert(schedule);
        // 插入后立即登记，避免同一批次内重复生成
        existedKeys.add(key);
        return 1;
    }

    private String scheduleKey(Long doctorId, LocalDate workDate, String shift) {
        return doctorId + "|" + workDate + "|" + shift;
    }

}
