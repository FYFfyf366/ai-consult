package com.sky.service.impl;

import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.dto.AuditPageQueryDTO;
import com.sky.dto.InternalAuditDTO;
import com.sky.entity.AuditLog;
import com.sky.mapper.AuditLogMapper;
import com.sky.result.PageResult;
import com.sky.service.AuditService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 审计日志业务实现
 */
@Service
@Slf4j
public class AuditServiceImpl implements AuditService {

    @Autowired
    private AuditLogMapper auditLogMapper;

    @Override
    public PageResult page(AuditPageQueryDTO auditPageQueryDTO) {
        PageHelper.startPage(auditPageQueryDTO.getPage(), auditPageQueryDTO.getPageSize());
        Page<AuditLog> page = auditLogMapper.pageQuery(auditPageQueryDTO);
        return new PageResult(page.getTotal(), page.getResult());
    }

    @Override
    public void save(InternalAuditDTO auditDTO) {
        AuditLog auditLog = AuditLog.builder()
                .userId(auditDTO.getUserId())
                .userType(auditDTO.getUserType())
                .action(auditDTO.getAction())
                .target(auditDTO.getTarget())
                .detail(auditDTO.getDetail())
                .build();
        auditLogMapper.insert(auditLog);
        log.debug("写入审计日志：userType={}，action={}，target={}",
                auditDTO.getUserType(), auditDTO.getAction(), auditDTO.getTarget());
    }

}
