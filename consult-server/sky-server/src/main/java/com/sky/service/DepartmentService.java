package com.sky.service;

import com.sky.dto.DepartmentPageQueryDTO;
import com.sky.entity.Department;
import com.sky.result.PageResult;

import java.util.List;

/**
 * 科室业务
 */
public interface DepartmentService {

    /**
     * 条件查询科室列表（患者端/管理端共用）
     */
    List<Department> list(String keyword, Integer status);

    /**
     * 分页查询
     */
    PageResult page(DepartmentPageQueryDTO departmentPageQueryDTO);

    /**
     * 新增科室
     */
    void save(Department department);

    /**
     * 修改科室
     */
    void update(Department department);

    /**
     * 删除科室
     */
    void deleteById(Long id);

    /**
     * 启用/停用
     */
    void updateStatus(Long id, Integer status);

}
