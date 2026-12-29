package com.sky.service.impl;

import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.constant.MessageConstant;
import com.sky.dto.DepartmentPageQueryDTO;
import com.sky.entity.Department;
import com.sky.exception.BaseException;
import com.sky.exception.DeletionNotAllowedException;
import com.sky.mapper.DepartmentMapper;
import com.sky.mapper.DoctorMapper;
import com.sky.result.PageResult;
import com.sky.service.DepartmentService;
import com.sky.utils.SqlUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 科室业务实现
 */
@Service
@Slf4j
public class DepartmentServiceImpl implements DepartmentService {

    @Autowired
    private DepartmentMapper departmentMapper;

    @Autowired
    private DoctorMapper doctorMapper;

    @Override
    public List<Department> list(String keyword, Integer status) {
        // LIKE 通配符转义（% _ !），与 mapper 中的 escape '!' 配合
        return departmentMapper.list(SqlUtil.escapeLike(keyword), status);
    }

    @Override
    public PageResult page(DepartmentPageQueryDTO departmentPageQueryDTO) {
        departmentPageQueryDTO.setName(SqlUtil.escapeLike(departmentPageQueryDTO.getName()));
        PageHelper.startPage(departmentPageQueryDTO.getPage(), departmentPageQueryDTO.getPageSize());
        Page<Department> page = departmentMapper.pageQuery(departmentPageQueryDTO);
        return new PageResult(page.getTotal(), page.getResult());
    }

    @Override
    public void save(Department department) {
        if (!StringUtils.hasText(department.getName())) {
            throw new BaseException("科室名称不能为空");
        }
        if (departmentMapper.getByName(department.getName()) != null) {
            throw new BaseException(MessageConstant.DEPARTMENT_NAME_EXISTS);
        }
        if (department.getStatus() == null) {
            department.setStatus(1);
        }
        if (department.getSort() == null) {
            department.setSort(100);
        }
        departmentMapper.insert(department);
        log.info("新增科室成功，id={}，name={}", department.getId(), department.getName());
    }

    @Override
    public void update(Department department) {
        if (department.getId() == null) {
            throw new BaseException("科室 id 不能为空");
        }
        Department exists = departmentMapper.getById(department.getId());
        if (exists == null) {
            throw new BaseException(MessageConstant.DEPARTMENT_NOT_FOUND);
        }
        if (StringUtils.hasText(department.getName())) {
            Department sameName = departmentMapper.getByName(department.getName());
            if (sameName != null && !sameName.getId().equals(department.getId())) {
                throw new BaseException(MessageConstant.DEPARTMENT_NAME_EXISTS);
            }
        }
        departmentMapper.update(department);
    }

    @Override
    public void deleteById(Long id) {
        Department exists = departmentMapper.getById(id);
        if (exists == null) {
            throw new BaseException(MessageConstant.DEPARTMENT_NOT_FOUND);
        }
        if (doctorMapper.countByDepartmentId(id) > 0) {
            throw new DeletionNotAllowedException(MessageConstant.DEPARTMENT_HAS_DOCTOR);
        }
        departmentMapper.deleteById(id);
        log.info("删除科室成功，id={}", id);
    }

    @Override
    public void updateStatus(Long id, Integer status) {
        Department exists = departmentMapper.getById(id);
        if (exists == null) {
            throw new BaseException(MessageConstant.DEPARTMENT_NOT_FOUND);
        }
        Department update = Department.builder().id(id).status(status).build();
        departmentMapper.update(update);
    }

}
