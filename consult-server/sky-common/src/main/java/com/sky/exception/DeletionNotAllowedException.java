package com.sky.exception;

/**
 * 业务数据不允许删除异常
 */
public class DeletionNotAllowedException extends BaseException {

    public DeletionNotAllowedException(String msg) {
        super(msg);
    }

}
