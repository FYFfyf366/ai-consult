package com.sky.utils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * MD5 工具类（演示项目密码存储用，生产环境应加盐并使用 BCrypt）
 * <p>
 * 密码存库统一走 {@link #hashPassword(String)}：在明文前拼接固定盐前缀后再做 MD5，
 * 避免直接存「裸 MD5」被彩虹表反查；{@link #matches(String, String)} 同时兼容
 * 历史遗留的无盐 MD5 摘要，保证存量账号仍可登录。
 */
public class Md5Util {

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    /** 密码固定盐前缀（新密码摘要 = md5(SALT_PREFIX + 明文)） */
    private static final String PASSWORD_SALT_PREFIX = "consult$";

    /**
     * 计算字符串的 MD5 摘要（32 位小写）
     * 注意：该方法保持原样不变，其它非密码场景仍在使用
     */
    public static String md5(String text) {
        if (text == null) {
            return null;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(HEX[(b >> 4) & 0x0F]);
                sb.append(HEX[b & 0x0F]);
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前 JDK 不支持 MD5 算法", e);
        }
    }

    /**
     * 计算加盐后的密码摘要：md5("consult$" + rawPassword)
     * 注册、改密等所有写入密码的地方都必须使用本方法
     */
    public static String hashPassword(String rawPassword) {
        if (rawPassword == null) {
            return null;
        }
        return md5(PASSWORD_SALT_PREFIX + rawPassword);
    }

    /**
     * 校验明文密码与已存储摘要是否一致
     * 同时接受「新加盐摘要」与「历史无盐 MD5 摘要」，便于存量演示数据继续登录
     */
    public static boolean matches(String rawPassword, String encodedPassword) {
        if (rawPassword == null || encodedPassword == null) {
            return false;
        }
        String salted = hashPassword(rawPassword);
        if (salted != null && salted.equalsIgnoreCase(encodedPassword)) {
            return true;
        }
        String legacy = md5(rawPassword);
        return legacy != null && legacy.equalsIgnoreCase(encodedPassword);
    }

}
