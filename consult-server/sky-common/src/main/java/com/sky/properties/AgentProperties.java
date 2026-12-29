package com.sky.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Agent 服务（FastAPI + LangGraph）相关配置
 */
@Component
@ConfigurationProperties(prefix = "sky.agent")
@Data
public class AgentProperties {

    /** Agent 服务基址，本地约定 8010（8001 已被其他项目占用） */
    private String baseUrl = "http://127.0.0.1:8010";

    /**
     * 内部调用令牌，写入请求头 X-Internal-Token
     * 不在代码里给默认值：application.yml 只从环境变量 SKY_INTERNAL_TOKEN 读取（本地 dev profile 除外）
     */
    private String internalToken;

    /** 建连超时（毫秒） */
    private long connectTimeout = 10000L;

    /** 读超时（毫秒） */
    private long readTimeout = 180000L;

    /** SseEmitter 超时（毫秒） */
    private long streamTimeout = 300000L;

}
