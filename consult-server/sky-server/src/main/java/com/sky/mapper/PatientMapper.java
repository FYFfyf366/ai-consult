package com.sky.mapper;

import com.sky.annotation.AutoFill;
import com.sky.entity.Patient;
import com.sky.enumeration.OperationType;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 患者 Mapper
 */
@Mapper
public interface PatientMapper {

    /**
     * 根据手机号查询患者（登录用）
     */
    @Select("select * from patient where phone = #{phone}")
    Patient getByPhone(String phone);

    /**
     * 根据 id 查询患者
     */
    @Select("select * from patient where id = #{id}")
    Patient getById(Long id);

    /**
     * 新增患者（注册）
     */
    @AutoFill(OperationType.INSERT)
    void insert(Patient patient);

    /**
     * 修改患者资料
     */
    @AutoFill(OperationType.UPDATE)
    void update(Patient patient);

}
