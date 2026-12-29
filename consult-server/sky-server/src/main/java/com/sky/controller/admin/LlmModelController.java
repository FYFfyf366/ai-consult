package com.sky.controller.admin;

import com.sky.annotation.RequireAdmin;
import com.sky.entity.LlmModel;
import com.sky.result.Result;
import com.sky.service.LlmModelService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 管理端 - 模型配置接口（仅管理员可操作）
 */
@RestController
@RequireAdmin
@RequestMapping("/admin/llm-model")
@Slf4j
@Api(tags = "管理端-模型配置接口")
public class LlmModelController {

    @Autowired
    private LlmModelService llmModelService;

    @GetMapping
    @ApiOperation("模型配置列表（apiKey 脱敏）")
    public Result<List<LlmModel>> list() {
        return Result.success(llmModelService.list());
    }

    @PostMapping
    @ApiOperation("新增模型配置")
    public Result<String> save(@RequestBody LlmModel llmModel) {
        llmModelService.save(llmModel);
        return Result.success();
    }

    @PutMapping
    @ApiOperation("修改模型配置")
    public Result<String> update(@RequestBody LlmModel llmModel) {
        llmModelService.update(llmModel);
        return Result.success();
    }

    @DeleteMapping
    @ApiOperation("删除模型配置")
    public Result<String> delete(Long id) {
        llmModelService.deleteById(id);
        return Result.success();
    }

    @PostMapping("/{id}/test")
    @ApiOperation("模型连通性测试")
    public Result<Map<String, Object>> test(@PathVariable Long id) {
        return Result.success(llmModelService.test(id));
    }

}
