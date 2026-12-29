package com.sky.mapper;

import com.github.pagehelper.Page;
import com.sky.annotation.AutoFill;
import com.sky.dto.KnowledgeDocPageQueryDTO;
import com.sky.entity.KnowledgeDoc;
import com.sky.enumeration.OperationType;
import com.sky.vo.KnowledgeSearchVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 知识库文档 Mapper
 */
@Mapper
public interface KnowledgeDocMapper {

    @AutoFill(OperationType.INSERT)
    void insert(KnowledgeDoc knowledgeDoc);

    @AutoFill(OperationType.UPDATE)
    void update(KnowledgeDoc knowledgeDoc);

    void deleteById(Long id);

    @Select("select * from knowledge_doc where id = #{id}")
    KnowledgeDoc getById(Long id);

    Page<KnowledgeDoc> pageQuery(KnowledgeDocPageQueryDTO knowledgeDocPageQueryDTO);

    /**
     * 查询已发布文档（供 Agent 重建 Milvus 索引）
     */
    @Select("select id, title, category, content, source, status, milvus_indexed, create_time, update_time "
            + "from knowledge_doc where status = #{status} order by id asc")
    List<KnowledgeDoc> listByStatus(String status);

    /**
     * 按关键词在文档标题/正文中做兜底检索（Milvus 不可用时使用）
     */
    List<KnowledgeSearchVO> searchByDoc(@Param("tokens") List<String> tokens, @Param("limit") int limit);

    /**
     * 标记文档的向量索引状态
     */
    int updateMilvusIndexed(@Param("indexed") Integer indexed, @Param("status") String status);

}
