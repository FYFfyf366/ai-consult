package com.sky.mapper;

import com.github.pagehelper.Page;
import com.sky.annotation.AutoFill;
import com.sky.dto.DoctorPageQueryDTO;
import com.sky.entity.Doctor;
import com.sky.enumeration.OperationType;
import com.sky.vo.DoctorVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 医生 Mapper
 */
@Mapper
public interface DoctorMapper {

    @AutoFill(OperationType.INSERT)
    void insert(Doctor doctor);

    @AutoFill(OperationType.UPDATE)
    void update(Doctor doctor);

    void deleteById(Long id);

    @Select("select * from doctor where id = #{id}")
    Doctor getById(Long id);

    @Select("select count(1) from doctor where department_id = #{departmentId}")
    int countByDepartmentId(Long departmentId);

    /**
     * 条件查询医生（含科室名称）
     */
    List<DoctorVO> list(@Param("departmentId") Long departmentId,
                        @Param("keyword") String keyword,
                        @Param("status") Integer status);

    Page<DoctorVO> pageQuery(DoctorPageQueryDTO doctorPageQueryDTO);

}
