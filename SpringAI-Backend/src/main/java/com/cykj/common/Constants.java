package com.cykj.common;

/**
 * 系统常量：Redis key 前缀、过期时间等
 */
public class Constants {
    private Constants() {
    }

    /** 验证码 Redis key 前缀，完整 key = captcha:{captchaId} */
    public static final String CAPTCHA_PREFIX = "captcha:";

    /** 验证码过期时间（秒）—— 60 秒 */
    public static final long CAPTCHA_TTL = 60L;

    /** 登录 token Redis key 前缀，完整 key = login:token:{token} */
    public static final String LOGIN_TOKEN_PREFIX = "login:token:";

    /** token 过期时间（秒）—— 24 小时，与 JWT 过期保持一致 */
    public static final long LOGIN_TOKEN_TTL = 60 * 60 * 24L;

    /** 请求头中的认证字段前缀 */
    public static final String AUTH_HEADER = "Authorization";
    public static final String TOKEN_PREFIX = "Bearer ";

    // ========== 聊天模块 Redis key ==========

    /** 用户会话列表前缀，完整 key = chat:user:{userId}:sessions */
    public static final String CHAT_SESSIONS_PREFIX = "chat:user:";
    public static final String CHAT_SESSIONS_SUFFIX = ":sessions";

    /** 会话元信息前缀，完整 key = chat:session:{sessionId}:info */
    public static final String CHAT_SESSION_INFO_PREFIX = "chat:session:";
    public static final String CHAT_SESSION_INFO_SUFFIX = ":info";

    /** 会话消息列表前缀，完整 key = chat:session:{sessionId}:messages */
    public static final String CHAT_SESSION_MSG_PREFIX = "chat:session:";
    public static final String CHAT_SESSION_MSG_SUFFIX = ":messages";

    /** 聊天数据过期时间（秒）—— 7 天 */
    public static final long CHAT_TTL = 604800L;

    /** 发送给 AI 的上下文消息条数 */
    public static final int CHAT_CONTEXT_SIZE = 20;
}
