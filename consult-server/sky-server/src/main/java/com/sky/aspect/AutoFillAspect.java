package com.sky.aspect;

import com.sky.annotation.AutoFill;
import com.sky.constant.AutoFillConstant;
import com.sky.context.BaseContext;
import com.sky.enumeration.OperationType;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.time.LocalDateTime;

/**
 * 自定义切面，实现公共字段（create_time/update_time/create_user/update_user）自动填充
 */
@Aspect
@Component
@Slf4j
public class AutoFillAspect {

    /**
     * 切入点：mapper 包下所有加了 @AutoFill 注解的方法
     */
    @Pointcut("execution(* com.sky.mapper.*.*(..)) && @annotation(com.sky.annotation.AutoFill)")
    public void autoFillPointcut() {
    }

    @Before("autoFillPointcut()")
    public void autoFill(JoinPoint joinPoint) {
        log.debug("开始进行公共字段自动填充...");
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        AutoFill autoFill = signature.getMethod().getAnnotation(AutoFill.class);
        OperationType operationType = autoFill.value();

        Object[] args = joinPoint.getArgs();
        if (args == null || args.length == 0) {
            return;
        }
        Object entity = args[0];
        if (entity == null) {
            return;
        }

        LocalDateTime now = LocalDateTime.now();
        Long currentId = BaseContext.getCurrentId();

        if (operationType == OperationType.INSERT) {
            invokeIfPresent(entity, AutoFillConstant.SET_CREATE_TIME, LocalDateTime.class, now);
            invokeIfPresent(entity, AutoFillConstant.SET_UPDATE_TIME, LocalDateTime.class, now);
            invokeIfPresent(entity, AutoFillConstant.SET_CREATE_USER, Long.class, currentId);
            invokeIfPresent(entity, AutoFillConstant.SET_UPDATE_USER, Long.class, currentId);
        } else if (operationType == OperationType.UPDATE) {
            invokeIfPresent(entity, AutoFillConstant.SET_UPDATE_TIME, LocalDateTime.class, now);
            invokeIfPresent(entity, AutoFillConstant.SET_UPDATE_USER, Long.class, currentId);
        }
    }

    /**
     * 实体存在对应 setter 时才赋值（部分表没有 create_user/update_user 字段）
     */
    private void invokeIfPresent(Object entity, String methodName, Class<?> paramType, Object value) {
        try {
            Method method = entity.getClass().getDeclaredMethod(methodName, paramType);
            method.invoke(entity, value);
        } catch (NoSuchMethodException e) {
            log.debug("实体 {} 不存在 {} 方法，跳过该字段填充", entity.getClass().getSimpleName(), methodName);
        } catch (Exception e) {
            log.error("公共字段自动填充失败，实体={}，方法={}", entity.getClass().getSimpleName(), methodName, e);
        }
    }

}
