package com.sky.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 知识库文档
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KnowledgeDoc implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String title;

    /** 分类：就诊流程/科室介绍/常见病护理/挂号规则 等 */
    private String category;

    private String content;

    /** 来源说明 */
    private String source;

    /** 状态：draft/published */
    private String status;

    /** 是否已写入 Milvus 1是 0否 */
    private Integer milvusIndexed;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;

}
