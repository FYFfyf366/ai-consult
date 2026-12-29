package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 新建会话入参
 */
@Data
public class ConsultSessionDTO implements Serializable {

    /** 会话标题，可为空（默认取首条用户消息摘要） */
    private String title;

}
