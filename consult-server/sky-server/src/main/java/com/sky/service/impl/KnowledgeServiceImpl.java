package com.sky.service.impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.agent.AgentClient;
import com.sky.constant.InternalConstant;
import com.sky.constant.MessageConstant;
import com.sky.dto.KnowledgeDocPageQueryDTO;
import com.sky.entity.KnowledgeDoc;
import com.sky.exception.BaseException;
import com.sky.mapper.KnowledgeChunkMapper;
import com.sky.mapper.KnowledgeDocMapper;
import com.sky.result.PageResult;
import com.sky.service.KnowledgeService;
import com.sky.utils.SqlUtil;
import com.sky.vo.KnowledgeSearchVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 知识库业务实现
 */
@Service
@Slf4j
public class KnowledgeServiceImpl implements KnowledgeService {

    /** 关键词拆分后的最大词数，避免 SQL 过长 */
    private static final int MAX_TOKENS = 8;

    @Autowired
    private KnowledgeDocMapper knowledgeDocMapper;

    @Autowired
    private KnowledgeChunkMapper knowledgeChunkMapper;

    @Autowired
    private AgentClient agentClient;

    @Override
    public PageResult docPage(KnowledgeDocPageQueryDTO knowledgeDocPageQueryDTO) {
        // LIKE 通配符转义（% _ !），与 mapper 中的 escape '!' 配合
        knowledgeDocPageQueryDTO.setTitle(SqlUtil.escapeLike(knowledgeDocPageQueryDTO.getTitle()));
        PageHelper.startPage(knowledgeDocPageQueryDTO.getPage(), knowledgeDocPageQueryDTO.getPageSize());
        Page<KnowledgeDoc> page = knowledgeDocMapper.pageQuery(knowledgeDocPageQueryDTO);
        return new PageResult(page.getTotal(), page.getResult());
    }

    @Override
    public void saveDoc(KnowledgeDoc knowledgeDoc) {
        if (!StringUtils.hasText(knowledgeDoc.getTitle())) {
            throw new BaseException("文档标题不能为空");
        }
        if (!StringUtils.hasText(knowledgeDoc.getContent())) {
            throw new BaseException("文档内容不能为空");
        }
        if (!StringUtils.hasText(knowledgeDoc.getStatus())) {
            knowledgeDoc.setStatus(InternalConstant.DOC_DRAFT);
        }
        knowledgeDoc.setMilvusIndexed(0);
        knowledgeDocMapper.insert(knowledgeDoc);
        log.info("新增知识文档成功，id={}，title={}", knowledgeDoc.getId(), knowledgeDoc.getTitle());
    }

    @Override
    public void updateDoc(KnowledgeDoc knowledgeDoc) {
        if (knowledgeDoc.getId() == null) {
            throw new BaseException("文档 id 不能为空");
        }
        if (knowledgeDocMapper.getById(knowledgeDoc.getId()) == null) {
            throw new BaseException(MessageConstant.KNOWLEDGE_DOC_NOT_FOUND);
        }
        // 内容变化后需要重新建索引
        knowledgeDoc.setMilvusIndexed(0);
        knowledgeDocMapper.update(knowledgeDoc);
    }

    @Override
    public void deleteDoc(Long id) {
        if (knowledgeDocMapper.getById(id) == null) {
            throw new BaseException(MessageConstant.KNOWLEDGE_DOC_NOT_FOUND);
        }
        knowledgeChunkMapper.deleteByDocId(id);
        knowledgeDocMapper.deleteById(id);
        log.info("删除知识文档成功，id={}", id);
    }

    @Override
    public void publish(Long id) {
        KnowledgeDoc doc = knowledgeDocMapper.getById(id);
        if (doc == null) {
            throw new BaseException(MessageConstant.KNOWLEDGE_DOC_NOT_FOUND);
        }
        KnowledgeDoc update = KnowledgeDoc.builder()
                .id(id)
                .status(InternalConstant.DOC_PUBLISHED)
                .milvusIndexed(0)
                .build();
        knowledgeDocMapper.update(update);
        log.info("知识文档发布成功，id={}", id);
    }

    @Override
    public Map<String, Object> reindex() {
        List<KnowledgeDoc> published = knowledgeDocMapper.listByStatus(InternalConstant.DOC_PUBLISHED);
        Map<String, Object> result = new HashMap<>();
        result.put("publishedCount", published.size());

        String response;
        try {
            response = agentClient.post("/api/v1/knowledge/reindex", null);
        } catch (IOException e) {
            log.error("调用 Agent 重建索引失败", e);
            throw new BaseException("Agent 服务不可达或调用失败，索引未重建：" + e.getMessage());
        }

        JSONObject json = null;
        try {
            json = JSON.parseObject(response);
        } catch (Exception e) {
            log.warn("Agent 重建索引返回内容非 JSON：{}", response);
        }
        result.put("agentResponse", json == null ? response : json);

        // 仅当 Agent 明确返回成功时才标记已索引
        boolean success = json != null
                && (json.getInteger("indexed") != null || Boolean.TRUE.equals(json.getBoolean("ok"))
                || json.getInteger("count") != null);
        if (success) {
            knowledgeDocMapper.updateMilvusIndexed(1, InternalConstant.DOC_PUBLISHED);
        } else {
            log.warn("Agent 重建索引返回内容无法确认成功，未标记索引状态：{}", response);
        }
        result.put("indexed", success);
        return result;
    }

    @Override
    public List<KnowledgeSearchVO> search(String keyword, int topK) {
        if (!StringUtils.hasText(keyword)) {
            return new ArrayList<>();
        }
        List<String> tokens = tokenize(keyword);
        if (tokens.isEmpty()) {
            return new ArrayList<>();
        }
        int limit = Math.max(topK * 4, 20);

        // 送进 SQL 的词做 LIKE 通配符转义（% _ !），打分时仍用未转义的原始词
        List<String> escapedTokens = new ArrayList<>();
        for (String token : tokens) {
            escapedTokens.add(SqlUtil.escapeLike(token));
        }

        List<KnowledgeSearchVO> candidates;
        if (knowledgeChunkMapper.countAll() > 0) {
            candidates = knowledgeChunkMapper.searchByChunk(escapedTokens, limit);
        } else {
            candidates = knowledgeDocMapper.searchByDoc(escapedTokens, limit);
        }
        if (candidates == null || candidates.isEmpty()) {
            return new ArrayList<>();
        }

        // 相关度：命中关键词数 / 关键词总数
        for (KnowledgeSearchVO vo : candidates) {
            vo.setScore(score(vo.getTitle(), vo.getContent(), tokens));
        }
        candidates.sort(Comparator.comparing(KnowledgeSearchVO::getScore).reversed());
        return candidates.size() > topK ? new ArrayList<>(candidates.subList(0, topK)) : candidates;
    }

    @Override
    public List<KnowledgeDoc> listPublished() {
        return knowledgeDocMapper.listByStatus(InternalConstant.DOC_PUBLISHED);
    }

    /**
     * 简单中文分词：按标点/空白切分，并对长句补充二元片段，保证 LIKE 检索可用
     */
    private List<String> tokenize(String keyword) {
        Set<String> tokens = new LinkedHashSet<>();
        String cleaned = keyword.replaceAll("[\\p{Punct}\\s，。、；：？！【】（）《》“”‘’]", " ").trim();
        for (String part : cleaned.split("\\s+")) {
            if (part.length() >= 2) {
                tokens.add(part);
                if (part.length() > 4) {
                    // 长句按 2 字滑窗补充，提升召回
                    for (int i = 0; i + 2 <= part.length() && tokens.size() < MAX_TOKENS; i += 2) {
                        tokens.add(part.substring(i, i + 2));
                    }
                }
            }
        }
        List<String> result = new ArrayList<>(tokens);
        return result.size() > MAX_TOKENS ? result.subList(0, MAX_TOKENS) : result;
    }

    private Double score(String title, String content, List<String> tokens) {
        int hit = 0;
        String titleText = title == null ? "" : title;
        String contentText = content == null ? "" : content;
        for (String token : tokens) {
            if (titleText.contains(token) || contentText.contains(token)) {
                hit++;
            }
        }
        return tokens.isEmpty() ? 0D : (double) hit / tokens.size();
    }

}
