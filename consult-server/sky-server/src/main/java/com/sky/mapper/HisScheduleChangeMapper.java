package com.sky.mapper;

import com.github.pagehelper.Page;
import com.sky.annotation.AutoFill;
import com.sky.dto.HisChangePageQueryDTO;
import com.sky.entity.HisScheduleChange;
import com.sky.enumeration.OperationType;
import com.sky.vo.HisChangeVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

/**
 * HIS 排班变动（停诊 / 加号）Mapper
 */
@Mapper
public interface HisScheduleChangeMapper {

    @AutoFill(OperationType.INSERT)
    void insert(HisScheduleChange hisScheduleChange);

    void update(HisScheduleChange hisScheduleChange);

    void deleteById(Long id);

    @Select("select * from his_schedule_change where id = #{id}")
    HisScheduleChange getById(Long id);

    /**
     * 条件查询变动记录（含医生、科室名称）
     */
    List<HisChangeVO> list(@Param("workDate") LocalDate workDate,
                           @Param("doctorId") Long doctorId,
                           @Param("departmentId") Long departmentId,
                           @Param("changeType") String changeType);

    Page<HisChangeVO> pageQuery(HisChangePageQueryDTO hisChangePageQueryDTO);

}
