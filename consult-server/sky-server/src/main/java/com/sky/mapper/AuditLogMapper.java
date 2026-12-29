package com.sky.mapper;

import com.github.pagehelper.Page;
import com.sky.annotation.AutoFill;
import com.sky.dto.AuditPageQueryDTO;
import com.sky.entity.AuditLog;
import com.sky.enumeration.OperationType;
import org.apache.ibatis.annotations.Mapper;

/**
 * 审计日志 Mapper
 */
@Mapper
public interface AuditLogMapper {

    @AutoFill(OperationType.INSERT)
    void insert(AuditLog auditLog);

    Page<AuditLog> pageQuery(AuditPageQueryDTO auditPageQueryDTO);

}
