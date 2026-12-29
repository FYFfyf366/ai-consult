package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 知识文档分页查询入参
 */
@Data
public class KnowledgeDocPageQueryDTO implements Serializable {

    private String title;

    private String category;

    private String status;

    private int page = 1;

    private int pageSize = 10;

}
