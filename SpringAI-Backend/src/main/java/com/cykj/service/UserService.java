package com.cykj.service;

import com.cykj.dto.CaptchaResponse;
import com.cykj.dto.LoginRequest;
import com.cykj.dto.LoginResponse;
import com.cykj.dto.ProfileDTO;
import com.cykj.dto.RegisterRequest;
import com.cykj.dto.UpdateProfileRequest;
import org.springframework.web.multipart.MultipartFile;

public interface UserService {

    /** 生成验证码：图片 base64 + captchaId，验证码存入 Redis（60s 过期） */
    CaptchaResponse generateCaptcha();

    /** 登录：校验验证码 + 密码，生成 JWT 并存入 Redis */
    LoginResponse login(LoginRequest req);

    /** 注册：校验唯一性，BCrypt 加密密码后存入 MySQL */
    void register(RegisterRequest req);

    /** 上传头像到 Minio，返回可访问 URL */
    String uploadAvatar(MultipartFile file);

    /** 获取当前登录用户资料 */
    ProfileDTO getProfile();

    /** 更新用户资料（昵称、邮箱、头像），校验邮箱唯一性 */
    ProfileDTO updateProfile(UpdateProfileRequest req);
}
