package com.sky.config;

import com.sky.properties.AgentProperties;
import lombok.extern.slf4j.Slf4j;
import okhttp3.ConnectionPool;
import okhttp3.OkHttpClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 流式问诊相关的基础设施配置：OkHttp 客户端 + SSE 转发线程池
 */
@Configuration
@Slf4j
public class AgentConfig {

    /**
     * 调用 Agent 的 OkHttp 客户端（用于健康检查、重建索引、删除会话等非流式调用）
     * 允许连接级重试：这几个接口自身幂等，重试不会造成副作用。
     */
    @Bean
    public OkHttpClient okHttpClient(AgentProperties agentProperties) {
        log.info("初始化 OkHttp 客户端，Agent 基址={}", agentProperties.getBaseUrl());
        return new OkHttpClient.Builder()
                .connectTimeout(agentProperties.getConnectTimeout(), TimeUnit.MILLISECONDS)
                .readTimeout(agentProperties.getReadTimeout(), TimeUnit.MILLISECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build();
    }

    /**
     * SSE 流式问诊专用客户端。
     *
     * 关键点：连接池容量设为 0，即**每次都新建连接、用完即关**。
     * 原因：Agent 侧是 uvicorn，默认 keep-alive 只有 5 秒；而后端会复用连接池里的连接。
     * 只要两次问诊间隔超过 5 秒，OkHttp 就会拿到一条已被服务端静默关闭的连接，抛出
     * "你的主机中的软件中止了一个已建立的连接"（SocketException）——用户看到的就是
     * 「Agent 当前不可达」，但 Agent 其实是好的。流式请求又不能随便重试（可能已经
     * 触发了模型调用/下单），所以这里从根上不复用连接，而不是靠重试兜。
     */
    @Bean("agentStreamOkHttpClient")
    public OkHttpClient agentStreamOkHttpClient(AgentProperties agentProperties) {
        return new OkHttpClient.Builder()
                .connectTimeout(agentProperties.getConnectTimeout(), TimeUnit.MILLISECONDS)
                .readTimeout(agentProperties.getReadTimeout(), TimeUnit.MILLISECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                // 已建立后不重试：避免同一次问诊重复调用模型（甚至重复下单）
                .retryOnConnectionFailure(false)
                // 不复用连接：规避 Agent 侧 keep-alive 超时导致的陈旧连接
                .connectionPool(new ConnectionPool(0, 1, TimeUnit.MILLISECONDS))
                .build();
    }

    /**
     * SSE 转发专用线程池：每个问诊请求占用一个线程读取 Agent 输出
     */
    @Bean("consultStreamExecutor")
    public ThreadPoolTaskExecutor consultStreamExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(16);
        executor.setQueueCapacity(64);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("consult-stream-");
        // 用 AbortPolicy 而不是 CallerRunsPolicy：饱和时立刻拒绝并抛 TaskRejectedException，
        // 由 ConsultationServiceImpl.stream 转成明确的业务提示，
        // 避免把耗时的 SSE 读流任务丢回 Tomcat 请求线程上执行而拖垮整个容器
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        executor.initialize();
        return executor;
    }

}
