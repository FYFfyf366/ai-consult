package com.sky.interceptor;

import com.alibaba.fastjson.JSON;
import com.sky.constant.InternalConstant;
import com.sky.constant.MessageConstant;
import com.sky.properties.AgentProperties;
import com.sky.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 内部接口令牌校验拦截器：校验请求头 X-Internal-Token
 * 仅作用于 /internal/**，不参与 admin/user 的 JWT 校验
 */
@Component
@Slf4j
public class InternalTokenInterceptor implements HandlerInterceptor {

    @Autowired
    private AgentProperties agentProperties;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }

        String token = request.getHeader(InternalConstant.INTERNAL_TOKEN_HEADER);
        String expected = agentProperties.getInternalToken();
        // 常量时间比较（避免逐字符比较带来的时序侧信道）；token 或期望值为空直接拒绝
        if (expected != null && token != null
                && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8))) {
            return true;
        }

        log.warn("内部接口令牌校验失败，uri={}，headerToken 是否为空={}，配置的令牌是否为空={}",
                request.getRequestURI(), token == null, expected == null);
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(JSON.toJSONString(Result.error(MessageConstant.INTERNAL_TOKEN_INVALID)));
        response.getWriter().flush();
        return false;
    }

}
