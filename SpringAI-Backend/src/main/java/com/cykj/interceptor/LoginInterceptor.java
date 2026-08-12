package com.cykj.interceptor;

import com.alibaba.fastjson.JSON;
import com.cykj.common.Constants;
import com.cykj.common.Result;
import com.cykj.util.JwtUtils;
import com.cykj.util.UserContext;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 登录鉴权拦截器：
 * 1. 从请求头取出 token
 * 2. 用 token 查询 Redis 验证有效性（login:token:{token} 是否存在）
 * 3. 不存在或已过期 → 返回 401 "请重新登录"
 * 4. 有效 → 解析 userId 写入 UserContext，放行
 */
@Slf4j
@Component
public class LoginInterceptor implements HandlerInterceptor {

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String auth = request.getHeader(Constants.AUTH_HEADER);
        if (!StringUtils.hasText(auth) || !auth.startsWith(Constants.TOKEN_PREFIX)) {
            return writeUnauthorized(response);
        }
        String token = auth.substring(Constants.TOKEN_PREFIX.length());

        // 查询 Redis 验证 token 是否有效
        Object userIdObj = redisTemplate.opsForValue().get(Constants.LOGIN_TOKEN_PREFIX + token);
        if (userIdObj == null) {
            return writeUnauthorized(response);
        }

        // 解析 JWT 获取用户信息（双重校验）
        try {
            Claims claims = JwtUtils.parseJWT(token);
            Long userId = Long.valueOf(claims.get("userId").toString());
            UserContext.setCurrentId(userId);
        } catch (Exception e) {
            log.warn("JWT 解析失败: {}", e.getMessage());
            return writeUnauthorized(response);
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        // 清理 ThreadLocal，避免内存泄漏
        UserContext.clear();
    }

    /**
     * 返回 401 + "请重新登录"，前端拦截器收到 401 后自动跳转登录页
     */
    private boolean writeUnauthorized(HttpServletResponse response) throws Exception {
        response.setStatus(401);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(JSON.toJSONString(Result.error(401, "请重新登录")));
        return false;
    }
}
