package com.sky.interceptor;

import com.alibaba.fastjson.JSON;
import com.sky.annotation.RequireAdmin;
import com.sky.constant.JwtClaimsConstant;
import com.sky.context.BaseContext;
import com.sky.properties.JwtProperties;
import com.sky.result.Result;
import com.sky.utils.JwtUtil;
import io.jsonwebtoken.Claims;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;

/**
 * jwt令牌校验的拦截器（管理端员工，请求头 token）
 * 同时负责管理端最小权限校验：带 @RequireAdmin 的接口只允许 role=admin 的员工调用
 */
@Component
@Slf4j
public class JwtTokenAdminInterceptor implements HandlerInterceptor {

    /** 管理员角色值（与 employee.role 字段一致） */
    private static final String ROLE_ADMIN = "admin";

    @Autowired
    private JwtProperties jwtProperties;

    /**
     * 校验jwt
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        //判断当前拦截到的是Controller的方法还是其他资源
        if (!(handler instanceof HandlerMethod)) {
            //当前拦截到的不是动态方法，直接放行
            return true;
        }

        //1、从请求头中获取令牌
        String token = request.getHeader(jwtProperties.getAdminTokenName());

        //2、校验令牌
        String role;
        try {
            log.debug("管理端 jwt 校验，uri={}", request.getRequestURI());
            Claims claims = JwtUtil.parseJWT(jwtProperties.getAdminSecretKey(), token);
            Long empId = Long.valueOf(claims.get(JwtClaimsConstant.EMP_ID).toString());
            Object roleClaim = claims.get(JwtClaimsConstant.ROLE);
            role = roleClaim == null ? null : roleClaim.toString();
            BaseContext.setCurrentId(empId);
            BaseContext.setCurrentRole(role);
        } catch (Exception ex) {
            //不通过，响应401状态码
            log.warn("管理端 jwt 校验失败，uri={}，原因：{}", request.getRequestURI(), ex.getMessage());
            response.setStatus(401);
            return false;
        }

        //3、角色校验：方法或类上带 @RequireAdmin 时必须 role=admin
        HandlerMethod handlerMethod = (HandlerMethod) handler;
        boolean requireAdmin = handlerMethod.hasMethodAnnotation(RequireAdmin.class)
                || handlerMethod.getBeanType().isAnnotationPresent(RequireAdmin.class);
        if (requireAdmin && !ROLE_ADMIN.equals(role)) {
            log.warn("管理端越权访问被拒绝，uri={}，empId={}，role={}", request.getRequestURI(),
                    BaseContext.getCurrentId(), role);
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(JSON.toJSONString(Result.error(
                    "该功能仅管理员（admin）可用，当前登录账号角色是 " + (role == null ? "未知" : role)
                            + "；如需此功能请用 admin 账号登录")));
            response.getWriter().flush();
            return false;
        }

        //4、通过，放行
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        BaseContext.removeCurrentId();
        BaseContext.removeCurrentRole();
    }

}
