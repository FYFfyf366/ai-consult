package com.sky.exception;

/**
 * 预约相关业务异常（号源不足、状态不允许取消等）
 */
public class AppointmentBusinessException extends BaseException {

    public AppointmentBusinessException(String msg) {
        super(msg);
    }

}
