package com.sky.agent;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.sky.constant.InternalConstant;
import com.sky.properties.AgentProperties;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * Agent（FastAPI + LangGraph）服务客户端
 * 负责构造流式请求、以及少量同步调用（重建索引、模型连通性测试）
 */
@Component
@Slf4j
public class AgentClient {

    private static final MediaType JSON_MEDIA_TYPE = MediaType.parse("application/json; charset=utf-8");

    @Autowired
    private OkHttpClient okHttpClient;

    /**
     * 流式问诊专用客户端：连接池容量为 0，不复用连接，避免 Agent 侧 keep-alive 超时
     * 后拿到陈旧连接而报「连接被中止」（详见 AgentConfig#agentStreamOkHttpClient）。
     */
    @Autowired
    @Qualifier("agentStreamOkHttpClient")
    private OkHttpClient agentStreamOkHttpClient;

    @Autowired
    private AgentProperties agentProperties;

    /**
     * 构造问诊流式调用（SSE），调用方负责读取响应流并关闭
     *
     * @param sessionKey 会话标识（Agent 的 thread_id）
     * @param patientId  患者 id
     * @param message    用户输入
     */
    public Call newConsultStreamCall(String sessionKey, Long patientId, String message) {
        JSONObject body = new JSONObject();
        body.put("sessionKey", sessionKey);
        body.put("patientId", patientId);
        body.put("message", message);

        Request request = new Request.Builder()
                .url(trimTrailingSlash(agentProperties.getBaseUrl()) + "/api/v1/consult/stream")
                .addHeader(InternalConstant.INTERNAL_TOKEN_HEADER, agentProperties.getInternalToken())
                .addHeader("Accept", "text/event-stream")
                .post(RequestBody.create(body.toJSONString(), JSON_MEDIA_TYPE))
                .build();
        return agentStreamOkHttpClient.newCall(request);
    }

    /**
     * 同步 POST 调用 Agent 接口（非流式）
     *
     * @param path 例如 /api/v1/knowledge/reindex
     * @param body 请求体（可为 null）
     * @return 响应体字符串
     */
    public String post(String path, Object body) throws IOException {
        String json = body == null ? "{}" : JSON.toJSONString(body);
        Request request = new Request.Builder()
                .url(trimTrailingSlash(agentProperties.getBaseUrl()) + path)
                .addHeader(InternalConstant.INTERNAL_TOKEN_HEADER, agentProperties.getInternalToken())
                .post(RequestBody.create(json, JSON_MEDIA_TYPE))
                .build();

        // 同步调用使用较短的读超时，避免管理端操作长时间挂起
        OkHttpClient syncClient = okHttpClient.newBuilder()
                .readTimeout(120, TimeUnit.SECONDS)
                .build();

        try (Response response = syncClient.newCall(request).execute()) {
            ResponseBody responseBody = response.body();
            String text = responseBody == null ? "" : responseBody.string();
            if (!response.isSuccessful()) {
                throw new IOException("Agent 接口返回异常状态码 " + response.code() + "，响应：" + preview(text));
            }
            return text;
        }
    }

    /**
     * 同步 DELETE 调用 Agent 接口（例如删除会话 thread）
     * 与 post() 一样使用短超时，不能沿用流式场景的 180s 读超时
     */
    public String delete(String path) throws IOException {
        Request request = new Request.Builder()
                .url(trimTrailingSlash(agentProperties.getBaseUrl()) + path)
                .addHeader(InternalConstant.INTERNAL_TOKEN_HEADER, agentProperties.getInternalToken())
                .delete()
                .build();

        OkHttpClient shortTimeoutClient = okHttpClient.newBuilder()
                .readTimeout(30, TimeUnit.SECONDS)
                .build();

        try (Response response = shortTimeoutClient.newCall(request).execute()) {
            ResponseBody responseBody = response.body();
            String text = responseBody == null ? "" : responseBody.string();
            if (!response.isSuccessful()) {
                throw new IOException("Agent 接口返回异常状态码 " + response.code() + "，响应：" + preview(text));
            }
            return text;
        }
    }

    /**
     * Agent 健康检查，返回 true 表示 /api/v1/health 可访问
     */
    public boolean health() {
        Request request = new Request.Builder()
                .url(trimTrailingSlash(agentProperties.getBaseUrl()) + "/api/v1/health")
                .addHeader(InternalConstant.INTERNAL_TOKEN_HEADER, agentProperties.getInternalToken())
                .get()
                .build();
        try (Response response = okHttpClient.newCall(request).execute()) {
            return response.isSuccessful();
        } catch (Exception e) {
            log.warn("Agent 健康检查失败：{}", e.getMessage());
            return false;
        }
    }

    private String trimTrailingSlash(String url) {
        if (url == null) {
            return "";
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private String preview(String text) {
        if (text == null) {
            return "";
        }
        return text.length() > 300 ? text.substring(0, 300) + "..." : text;
    }

}
