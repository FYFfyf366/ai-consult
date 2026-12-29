package com.sky.mapper;

import com.github.pagehelper.Page;
import com.sky.annotation.AutoFill;
import com.sky.dto.SchedulePageQueryDTO;
import com.sky.entity.DoctorSchedule;
import com.sky.enumeration.OperationType;
import com.sky.vo.ScheduleVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

/**
 * 排班 / 号源 Mapper
 */
@Mapper
public interface DoctorScheduleMapper {

    @AutoFill(OperationType.INSERT)
    void insert(DoctorSchedule doctorSchedule);

    @AutoFill(OperationType.UPDATE)
    void update(DoctorSchedule doctorSchedule);

    void deleteById(Long id);

    @Select("select * from doctor_schedule where id = #{id}")
    DoctorSchedule getById(Long id);

    @Select("select count(1) from doctor_schedule where doctor_id = #{doctorId}")
    int countByDoctorId(Long doctorId);

    /**
     * 查询某医生某天某班次是否已有排班
     */
    @Select("select * from doctor_schedule where doctor_id = #{doctorId} and work_date = #{workDate} and shift = #{shift} limit 1")
    DoctorSchedule getByDoctorDateShift(@Param("doctorId") Long doctorId,
                                        @Param("workDate") LocalDate workDate,
                                        @Param("shift") String shift);

    /**
     * 一次性查询某个日期区间内的所有排班（批量生成时用于替换循环内的 N+1 查询）
     * 只取 doctor_id / work_date / shift 三列用于内存判重
     */
    @Select("select doctor_id, work_date, shift from doctor_schedule "
            + "where work_date between #{start} and #{end}")
    List<DoctorSchedule> listByDateRange(@Param("start") LocalDate start, @Param("end") LocalDate end);

    /**
     * 乐观扣减号源：仅当剩余号源大于 0、排班正常且排班日期未过期时成功（返回受影响行数）
     */
    int deductQuota(@Param("id") Long id);

    /**
     * 取消预约回补号源：不超过总号源
     */
    int restoreQuota(@Param("id") Long id);

    /**
     * 条件查询排班（含医生、科室名称）
     */
    List<ScheduleVO> list(@Param("doctorId") Long doctorId,
                          @Param("departmentId") Long departmentId,
                          @Param("workDate") LocalDate workDate,
                          @Param("shift") String shift,
                          @Param("status") Integer status);

    Page<ScheduleVO> pageQuery(SchedulePageQueryDTO schedulePageQueryDTO);

}
