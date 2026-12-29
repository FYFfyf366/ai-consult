package com.sky.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 内部接口：已发布知识文档（供 Agent 重建 Milvus 索引）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InternalKnowledgeDocVO implements Serializable {

    private Long id;

    private String title;

    private String category;

    private String content;

    private String source;

}
