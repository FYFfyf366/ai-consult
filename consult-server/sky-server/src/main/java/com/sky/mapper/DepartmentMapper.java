package com.sky.mapper;

import com.github.pagehelper.Page;
import com.sky.annotation.AutoFill;
import com.sky.dto.DepartmentPageQueryDTO;
import com.sky.entity.Department;
import com.sky.enumeration.OperationType;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 科室 Mapper
 */
@Mapper
public interface DepartmentMapper {

    /**
     * 新增科室
     */
    @AutoFill(OperationType.INSERT)
    void insert(Department department);

    /**
     * 修改科室
     */
    @AutoFill(OperationType.UPDATE)
    void update(Department department);

    void deleteById(Long id);

    @Select("select * from department where id = #{id}")
    Department getById(Long id);

    @Select("select * from department where name = #{name} limit 1")
    Department getByName(String name);

    /**
     * 条件查询（名称模糊、状态、关键词同样作用于简介）
     */
    List<Department> list(@Param("keyword") String keyword, @Param("status") Integer status);

    Page<Department> pageQuery(DepartmentPageQueryDTO departmentPageQueryDTO);

}
