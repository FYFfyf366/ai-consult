package com.sky.mapper;

import com.sky.annotation.AutoFill;
import com.sky.entity.KnowledgeChunk;
import com.sky.enumeration.OperationType;
import com.sky.vo.KnowledgeSearchVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 知识分片 Mapper
 */
@Mapper
public interface KnowledgeChunkMapper {

    @AutoFill(OperationType.INSERT)
    void insert(KnowledgeChunk knowledgeChunk);

    void deleteByDocId(Long docId);

    @Select("select count(1) from knowledge_chunk")
    int countAll();

    /**
     * 按关键词在分片正文中做兜底检索
     */
    List<KnowledgeSearchVO> searchByChunk(@Param("tokens") List<String> tokens, @Param("limit") int limit);

}
