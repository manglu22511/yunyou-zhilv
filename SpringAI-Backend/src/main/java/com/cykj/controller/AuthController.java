package com.cykj.controller;

import com.cykj.common.Result;
import com.cykj.dto.CaptchaResponse;
import com.cykj.dto.LoginRequest;
import com.cykj.dto.LoginResponse;
import com.cykj.dto.RegisterRequest;
import com.cykj.service.UserService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证控制器：验证码、登录、注册（均无需登录鉴权）
 */
@RestController
@RequestMapping("/auth")
public class AuthController {

    @Autowired
    private UserService userService;

    /**
     * 获取验证码
     * 后端生成图片验证码，存入 Redis（60s 过期），返回 captchaId + base64 图片
     */
    @GetMapping("/captcha")
    public Result<CaptchaResponse> captcha() {
        return Result.success(userService.generateCaptcha());
    }

    /**
     * 用户登录
     * 校验验证码 + 密码后，生成 JWT 并存入 Redis
     */
    @PostMapping("/login")
    public Result<LoginResponse> login(@Valid @RequestBody LoginRequest req) {
        return Result.success("登录成功", userService.login(req));
    }

    /**
     * 用户注册
     * 校验唯一性后，BCrypt 加密密码存入 MySQL
     */
    @PostMapping("/register")
    public Result<Void> register(@Valid @RequestBody RegisterRequest req) {
        userService.register(req);
        return Result.success("注册成功", null);
    }
}
