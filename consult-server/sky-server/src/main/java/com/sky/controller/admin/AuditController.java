package com.sky.controller.admin;

import com.sky.annotation.RequireAdmin;
import com.sky.dto.AuditPageQueryDTO;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.service.AuditService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端 - 审计日志接口（仅管理员可查看）
 */
@RestController
@RequireAdmin
@RequestMapping("/admin/audit")
@Slf4j
@Api(tags = "管理端-审计日志接口")
public class AuditController {

    @Autowired
    private AuditService auditService;

    @GetMapping("/page")
    @ApiOperation("审计日志分页查询")
    public Result<PageResult> page(AuditPageQueryDTO auditPageQueryDTO) {
        return Result.success(auditService.page(auditPageQueryDTO));
    }

}
