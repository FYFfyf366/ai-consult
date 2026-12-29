package com.sky.controller.admin;

import com.sky.annotation.RequireAdmin;
import com.sky.entity.PromptConfig;
import com.sky.result.Result;
import com.sky.service.PromptConfigService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端 - 提示词配置接口（仅管理员可操作）
 */
@RestController
@RequireAdmin
@RequestMapping("/admin/prompt-config")
@Slf4j
@Api(tags = "管理端-提示词配置接口")
public class PromptConfigController {

    @Autowired
    private PromptConfigService promptConfigService;

    @GetMapping
    @ApiOperation("查询全部提示词配置")
    public Result<List<PromptConfig>> list() {
        return Result.success(promptConfigService.list());
    }

    @PutMapping
    @ApiOperation("更新提示词配置")
    public Result<String> update(@RequestBody PromptConfig promptConfig) {
        promptConfigService.update(promptConfig);
        return Result.success();
    }

}
