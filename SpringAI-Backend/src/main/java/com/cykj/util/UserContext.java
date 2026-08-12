package com.cykj.util;

/**
 * 当前登录用户上下文：拦截器解析 token 后写入，Controller/Service 读取
 * 基于 ThreadLocal，请求结束后由拦截器清理
 */
public class UserContext {
    private static final ThreadLocal<Long> CURRENT_USER = new ThreadLocal<>();

    public static void setCurrentId(Long id) {
        CURRENT_USER.set(id);
    }

    public static Long getCurrentId() {
        return CURRENT_USER.get();
    }

    public static void clear() {
        CURRENT_USER.remove();
    }

    private UserContext() {
    }
}
