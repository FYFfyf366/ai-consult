package com.sky.config;

import com.sky.interceptor.InternalTokenInterceptor;
import com.sky.interceptor.JwtTokenAdminInterceptor;
import com.sky.interceptor.JwtTokenUserInterceptor;
import com.sky.json.JacksonObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurationSupport;
import springfox.documentation.builders.ApiInfoBuilder;
import springfox.documentation.builders.PathSelectors;
import springfox.documentation.builders.RequestHandlerSelectors;
import springfox.documentation.service.ApiInfo;
import springfox.documentation.spi.DocumentationType;
import springfox.documentation.spring.web.plugins.Docket;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/**
 * 配置类，注册web层相关组件
 */
@Configuration
@Slf4j
public class WebMvcConfiguration extends WebMvcConfigurationSupport {

    @Autowired
    private JwtTokenAdminInterceptor jwtTokenAdminInterceptor;

    @Autowired
    private JwtTokenUserInterceptor jwtTokenUserInterceptor;

    @Autowired
    private InternalTokenInterceptor internalTokenInterceptor;

    /** 跨域来源白名单（逗号分隔），来自 sky.cors.allowed-origins */
    @Value("${sky.cors.allowed-origins}")
    private String corsAllowedOrigins;

    /**
     * 注册自定义拦截器
     * 注意：/internal/** 只由 InternalTokenInterceptor 校验内部令牌，不参与 admin/user 的 JWT 校验
     */
    @Override
    protected void addInterceptors(InterceptorRegistry registry) {
        log.info("开始注册自定义拦截器...");

        // 管理端：员工 token 请求头
        registry.addInterceptor(jwtTokenAdminInterceptor)
                .addPathPatterns("/admin/**")
                .excludePathPatterns("/admin/employee/login");

        // 患者端：authentication 请求头；登录/注册/公开信息查询放行
        registry.addInterceptor(jwtTokenUserInterceptor)
                .addPathPatterns("/user/**")
                .excludePathPatterns(
                        "/user/patient/login",
                        "/user/patient/register",
                        "/user/department/list",
                        "/user/doctor/list",
                        "/user/schedule/list",
                        "/user/his-change/list");

        // 内部接口：X-Internal-Token
        registry.addInterceptor(internalTokenInterceptor)
                .addPathPatterns("/internal/**");
    }

    /**
     * 通过knife4j生成接口文档（管理端）
     */
    @Bean
    public Docket docketAdmin() {
        return new Docket(DocumentationType.SWAGGER_2)
                .groupName("管理端接口")
                .apiInfo(apiInfo("管理端接口"))
                .select()
                .apis(RequestHandlerSelectors.basePackage("com.sky.controller.admin"))
                .paths(PathSelectors.any())
                .build();
    }

    /**
     * 通过knife4j生成接口文档（患者端）
     */
    @Bean
    public Docket docketUser() {
        return new Docket(DocumentationType.SWAGGER_2)
                .groupName("患者端接口")
                .apiInfo(apiInfo("患者端接口"))
                .select()
                .apis(RequestHandlerSelectors.basePackage("com.sky.controller.user"))
                .paths(PathSelectors.any())
                .build();
    }

    /**
     * 通过knife4j生成接口文档（Agent 内部接口）
     */
    @Bean
    public Docket docketInternal() {
        return new Docket(DocumentationType.SWAGGER_2)
                .groupName("Agent内部接口")
                .apiInfo(apiInfo("Agent内部接口"))
                .select()
                .apis(RequestHandlerSelectors.basePackage("com.sky.controller.internal"))
                .paths(PathSelectors.any())
                .build();
    }

    private ApiInfo apiInfo(String title) {
        return new ApiInfoBuilder()
                .title("AI 智能问诊系统 " + title)
                .version("1.0")
                .description("AI 智能问诊系统接口文档（Spring Boot 2.7.3 + MyBatis）")
                .build();
    }

    /**
     * 设置静态资源映射
     */
    @Override
    protected void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/doc.html").addResourceLocations("classpath:/META-INF/resources/");
        registry.addResourceHandler("/webjars/**").addResourceLocations("classpath:/META-INF/resources/webjars/");
    }

    /**
     * 跨域配置：前端 consult-vue 开发服务器直连后端时使用
     * 说明：带 allowCredentials(true) 时不能用通配符来源，改为读白名单
     * sky.cors.allowed-origins（逗号分隔，可用环境变量 SKY_CORS_ALLOWED_ORIGINS 覆盖）
     */
    @Override
    protected void addCorsMappings(CorsRegistry registry) {
        String[] allowedOrigins = StringUtils.tokenizeToStringArray(corsAllowedOrigins, ",");
        if (allowedOrigins.length == 0) {
            log.warn("未配置 sky.cors.allowed-origins，跨域请求将全部被拒绝");
        } else {
            log.info("跨域来源白名单：{}", Arrays.toString(allowedOrigins));
        }
        registry.addMapping("/**")
                .allowedOrigins(allowedOrigins)
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .exposedHeaders("Content-Type")
                .allowCredentials(true)
                .maxAge(3600);
    }

    /**
     * 扩展spring mvc的消息转换器（统一日期格式）
     */
    @Override
    protected void extendMessageConverters(List<HttpMessageConverter<?>> converters) {
        // SseEmitter 默认使用 ISO-8859-1 的 StringHttpMessageConverter 写 String，中文会变成“?”
        for (HttpMessageConverter<?> httpMessageConverter : converters) {
            if (httpMessageConverter instanceof StringHttpMessageConverter) {
                ((StringHttpMessageConverter) httpMessageConverter).setDefaultCharset(StandardCharsets.UTF_8);
            }
        }
        MappingJackson2HttpMessageConverter converter = new MappingJackson2HttpMessageConverter();
        converter.setObjectMapper(new JacksonObjectMapper());
        converters.add(0, converter);
    }
}
