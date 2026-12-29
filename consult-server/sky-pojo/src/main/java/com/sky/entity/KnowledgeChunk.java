package com.sky.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 知识分片元数据（向量 id 由 Agent 写入 Milvus 后回写）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KnowledgeChunk implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private Long docId;

    /** 分片序号（从 0 开始） */
    private Integer chunkIndex;

    private String content;

    /** Milvus 中的向量主键 */
    private String vectorId;

    /** 所属标题（小节标题） */
    private String heading;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

}
