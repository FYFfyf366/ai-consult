package com.sky.utils;

/**
 * SQL 相关工具
 */
public class SqlUtil {

    /** LIKE 语句使用的转义字符，必须与 mapper XML 中的 escape '!' 保持一致 */
    public static final String LIKE_ESCAPE = "!";

    /**
     * 转义 LIKE 关键字中的通配符：把 ! 转义为 !!，% 转义为 !%，_ 转义为 !_
     * <p>
     * 调用方在 Service 层对用户输入的 keyword 调用本方法后再传给 Mapper，
     * Mapper 中对应写法为：{@code like concat('%', #{keyword}, '%') escape '!'}
     * 这样用户输入的 % / _ 会被当作普通字符匹配，而不是任意通配符。
     */
    public static String escapeLike(String keyword) {
        if (keyword == null || keyword.isEmpty()) {
            return keyword;
        }
        return keyword.replace(LIKE_ESCAPE, LIKE_ESCAPE + LIKE_ESCAPE)
                .replace("%", LIKE_ESCAPE + "%")
                .replace("_", LIKE_ESCAPE + "_");
    }

}
