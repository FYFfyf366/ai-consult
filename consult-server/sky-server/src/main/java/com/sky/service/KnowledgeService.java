package com.sky.service;

import com.sky.dto.KnowledgeDocPageQueryDTO;
import com.sky.entity.KnowledgeDoc;
import com.sky.result.PageResult;
import com.sky.vo.KnowledgeSearchVO;

import java.util.List;
import java.util.Map;

/**
 * 知识库业务
 */
public interface KnowledgeService {

    PageResult docPage(KnowledgeDocPageQueryDTO knowledgeDocPageQueryDTO);

    void saveDoc(KnowledgeDoc knowledgeDoc);

    void updateDoc(KnowledgeDoc knowledgeDoc);

    void deleteDoc(Long id);

    /**
     * 发布文档（发布后才能被检索）
     */
    void publish(Long id);

    /**
     * 调用 Agent 重建 Milvus 索引
     */
    Map<String, Object> reindex();

    /**
     * MySQL 关键词兜底检索（Milvus 不可用时使用）
     */
    List<KnowledgeSearchVO> search(String keyword, int topK);

    /**
     * 已发布文档列表（供 Agent 拉取）
     */
    List<KnowledgeDoc> listPublished();

}
