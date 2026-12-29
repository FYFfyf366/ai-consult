package com.sky.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 内部接口：知识检索结果（MySQL 关键词兜底检索）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KnowledgeSearchVO implements Serializable {

    private String title;

    /** 分片 id（未分片时返回文档 id） */
    private Long chunkId;

    private String content;

    /** 相关度得分（MySQL LIKE 兜底检索时为命中关键词数量占比） */
    private Double score;

}
