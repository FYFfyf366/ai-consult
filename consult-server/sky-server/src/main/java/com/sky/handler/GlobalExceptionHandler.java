package com.sky.handler;

import com.sky.constant.MessageConstant;
import com.sky.exception.BaseException;
import com.sky.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.NoHandlerFoundException;

import javax.servlet.http.HttpServletResponse;
import javax.validation.ConstraintViolation;
import javax.validation.ConstraintViolationException;
import java.sql.SQLIntegrityConstraintViolationException;

/**
 * 全局异常处理器，统一返回 Result
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    /**
     * 捕获业务异常
     */
    @ExceptionHandler
    public Result<Object> exceptionHandler(BaseException ex) {
        log.error("业务异常：{}", ex.getMessage());
        return Result.error(ex.getMessage());
    }

    /**
     * 数据库唯一约束冲突
     */
    @ExceptionHandler
    public Result<Object> exceptionHandler(SQLIntegrityConstraintViolationException ex) {
        String msg = ex.getMessage();
        log.error("数据库约束异常：{}", msg);
        if (msg != null && msg.contains("Duplicate entry")) {
            String[] s = msg.split(" ");
            String value = s.length > 2 ? s[2] : "";
            return Result.error(value + MessageConstant.ALREADY_EXISTS_SUFFIX);
        }
        return Result.error(MessageConstant.UNKNOWN_ERROR);
    }

    /**
     * 唯一索引冲突（Spring 包装后的异常）
     */
    @ExceptionHandler
    public Result<Object> exceptionHandler(DuplicateKeyException ex) {
        log.error("唯一约束冲突：{}", ex.getMessage());
        return Result.error("数据已存在，请勿重复提交");
    }

    /**
     * 参数校验异常（@Validated 修饰的 JavaBean 参数）
     */
    @ExceptionHandler
    public Result<Object> exceptionHandler(MethodArgumentNotValidException ex) {
        FieldError fieldError = ex.getBindingResult().getFieldError();
        String msg = fieldError == null ? "参数校验失败" : fieldError.getDefaultMessage();
        log.warn("参数校验失败：{}", msg);
        return Result.error(msg);
    }

    /**
     * 参数校验异常（表单绑定）
     */
    @ExceptionHandler
    public Result<Object> exceptionHandler(BindException ex) {
        FieldError fieldError = ex.getBindingResult().getFieldError();
        String msg = fieldError == null ? "参数校验失败" : fieldError.getDefaultMessage();
        log.warn("参数绑定失败：{}", msg);
        return Result.error(msg);
    }

    /**
     * 参数校验异常（@RequestParam 上的约束）
     */
    @ExceptionHandler
    public Result<Object> exceptionHandler(ConstraintViolationException ex) {
        String msg = "参数校验失败";
        for (ConstraintViolation<?> violation : ex.getConstraintViolations()) {
            msg = violation.getMessage();
            break;
        }
        log.warn("参数校验失败：{}", msg);
        return Result.error(msg);
    }

    /**
     * 缺少必填请求参数
     */
    @ExceptionHandler
    public Result<Object> exceptionHandler(MissingServletRequestParameterException ex) {
        log.warn("缺少请求参数：{}", ex.getParameterName());
        return Result.error("缺少必要参数：" + ex.getParameterName());
    }

    /**
     * 请求体解析失败
     */
    @ExceptionHandler
    public Result<Object> exceptionHandler(HttpMessageNotReadableException ex) {
        log.warn("请求体解析失败：{}", ex.getMessage());
        return Result.error("请求体格式不正确");
    }

    /**
     * 请求路径没有匹配到任何 handler：404
     */
    @ExceptionHandler
    public Result<Object> exceptionHandler(NoHandlerFoundException ex, HttpServletResponse response) {
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        log.warn("接口不存在：{} {}", ex.getHttpMethod(), ex.getRequestURL());
        return Result.error("接口不存在：" + ex.getRequestURL());
    }

    /**
     * 请求方法不被支持：405
     */
    @ExceptionHandler
    public Result<Object> exceptionHandler(HttpRequestMethodNotSupportedException ex, HttpServletResponse response) {
        response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        log.warn("请求方法不支持：{}，支持的方法={}", ex.getMethod(), ex.getSupportedHttpMethods());
        return Result.error("请求方法不支持：" + ex.getMethod());
    }

    /**
     * 兜底异常：HTTP 状态码置为 500（业务异常 BaseException 仍保持 HTTP 200 + Result.error）
     */
    @ExceptionHandler
    public Result<Object> exceptionHandler(Exception ex, HttpServletResponse response) {
        response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        log.error("系统异常：", ex);
        return Result.error(MessageConstant.UNKNOWN_ERROR);
    }

}
