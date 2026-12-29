package com.sky.service;

import com.sky.dto.AuditPageQueryDTO;
import com.sky.dto.InternalAuditDTO;
import com.sky.result.PageResult;

/**
 * 审计日志业务
 */
public interface AuditService {

    PageResult page(AuditPageQueryDTO auditPageQueryDTO);

    /**
     * 写入审计日志（内部接口 / 管理端质检备注共用）
     */
    void save(InternalAuditDTO auditDTO);

}
