package com.sky.controller.admin;

import com.sky.annotation.RequireAdmin;
import com.sky.dto.KnowledgeDocPageQueryDTO;
import com.sky.entity.KnowledgeDoc;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.service.KnowledgeService;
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

import java.util.Map;

/**
 * 管理端 - 知识库接口（仅管理员可操作）
 */
@RestController
@RequireAdmin
@RequestMapping("/admin/knowledge")
@Slf4j
@Api(tags = "管理端-知识库接口")
public class KnowledgeController {

    @Autowired
    private KnowledgeService knowledgeService;

    @GetMapping("/doc")
    @ApiOperation("知识文档分页查询")
    public Result<PageResult> docPage(KnowledgeDocPageQueryDTO knowledgeDocPageQueryDTO) {
        return Result.success(knowledgeService.docPage(knowledgeDocPageQueryDTO));
    }

    @PostMapping("/doc")
    @ApiOperation("新增知识文档")
    public Result<String> saveDoc(@RequestBody KnowledgeDoc knowledgeDoc) {
        knowledgeService.saveDoc(knowledgeDoc);
        return Result.success();
    }

    @PutMapping("/doc")
    @ApiOperation("修改知识文档")
    public Result<String> updateDoc(@RequestBody KnowledgeDoc knowledgeDoc) {
        knowledgeService.updateDoc(knowledgeDoc);
        return Result.success();
    }

    @DeleteMapping("/doc")
    @ApiOperation("删除知识文档")
    public Result<String> deleteDoc(Long id) {
        knowledgeService.deleteDoc(id);
        return Result.success();
    }

    @PostMapping("/doc/{id}/publish")
    @ApiOperation("发布知识文档")
    public Result<String> publish(@PathVariable Long id) {
        knowledgeService.publish(id);
        return Result.success();
    }

    @PostMapping("/reindex")
    @ApiOperation("重建 Milvus 向量索引（调用 Agent）")
    public Result<Map<String, Object>> reindex() {
        return Result.success(knowledgeService.reindex());
    }

}
