package com.cykj.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cykj.common.Constants;
import com.cykj.dto.CaptchaResponse;
import com.cykj.dto.LoginRequest;
import com.cykj.dto.LoginResponse;
import com.cykj.dto.ProfileDTO;
import com.cykj.dto.RegisterRequest;
import com.cykj.dto.UpdateProfileRequest;
import com.cykj.dto.UserInfoDTO;
import com.cykj.entity.User;
import com.cykj.exception.BusinessException;
import com.cykj.mapper.UserMapper;
import com.cykj.service.UserService;
import com.cykj.util.ImageCodeUtils;
import com.cykj.util.JwtUtils;
import com.cykj.util.MinioUtils;
import com.cykj.util.UserContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 用户服务实现类
 */
@Slf4j
@Service
public class UserServiceImpl implements UserService {

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    @Autowired
    private MinioUtils minioUtils;

    /** BCrypt 编码器，用于密码加密与校验 */
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    /**
     * 生成验证码：
     * 1. 调用 ImageCodeUtils 生成图片验证码
     * 2. 以 captcha:{uuid} 为 key 存入 Redis，过期 60 秒
     * 3. 返回 captchaId + base64 图片
     */
    @Override
    public CaptchaResponse generateCaptcha() {
        ImageCodeUtils imageCode = new ImageCodeUtils();
        String code = imageCode.getCode();
        String captchaId = UUID.randomUUID().toString().replace("-", "");

        String key = Constants.CAPTCHA_PREFIX + captchaId;
        redisTemplate.opsForValue().set(key, code, Constants.CAPTCHA_TTL, TimeUnit.SECONDS);

        CaptchaResponse resp = new CaptchaResponse();
        resp.setCaptchaId(captchaId);
        try {
            resp.setImg(imageCode.writeBase64());
        } catch (Exception e) {
            log.error("验证码图片生成失败", e);
            throw new BusinessException(500, "验证码生成失败");
        }
        return resp;
    }

    /**
     * 登录流程：
     * 1. 从 Redis 取出验证码并立即删除（一次性使用），校验验证码
     * 2. 按用户名查询用户
     * 3. BCrypt 校验密码
     * 4. 生成 JWT，以 login:token:{token} 为 key 存入 Redis（24h 过期）
     * 5. 更新最后登录时间，返回 token + 用户信息
     */
    @Override
    public LoginResponse login(LoginRequest req) {
        // 1. 校验验证码
        String captchaKey = Constants.CAPTCHA_PREFIX + req.getCaptchaId();
        Object stored = redisTemplate.opsForValue().get(captchaKey);
        // 取出后立即删除，保证一次性
        redisTemplate.delete(captchaKey);
        if (stored == null) {
            throw new BusinessException(401, "验证码已过期，请重新获取");
        }
        if (!stored.toString().equalsIgnoreCase(req.getCaptcha())) {
            throw new BusinessException(401, "验证码错误");
        }

        // 2. 查询用户
        User user = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getUsername, req.getUsername()));
        if (user == null) {
            throw new BusinessException(401, "用户名或密码错误");
        }

        // 3. 校验密码
        System.out.println(user.getPassword());
        System.out.println(req.getPassword());
        if (!passwordEncoder.matches(req.getPassword(), user.getPassword())) {
            throw new BusinessException(401, "用户名或密码错误");
        }

        // 4. 生成 JWT 并存入 Redis
        Map<String, Object> claims = new HashMap<>();
        claims.put("userId", user.getId());
        claims.put("username", user.getUsername());
        String token = JwtUtils.generateJwt(claims);

        redisTemplate.opsForValue().set(
                Constants.LOGIN_TOKEN_PREFIX + token,
                String.valueOf(user.getId()),
                Constants.LOGIN_TOKEN_TTL,
                TimeUnit.SECONDS);

        // 5. 更新最后登录时间
        User update = new User();
        update.setId(user.getId());
        update.setLastLoginAt(LocalDateTime.now());
        userMapper.updateById(update);

        // 6. 组装响应并返回
        LoginResponse resp = new LoginResponse();
        resp.setToken(token);
        resp.setUserInfo(toUserInfo(user));
        return resp;
    }

    /**
     * 注册流程：
     * 1. 校验用户名唯一
     * 2. 校验邮箱唯一
     * 3. BCrypt 加密密码
     * 4. 存入 MySQL
     */
    @Override
    public void register(RegisterRequest req) {
        // 用户名唯一性校验
        Long usernameCount = userMapper.selectCount(
                new LambdaQueryWrapper<User>().eq(User::getUsername, req.getUsername()));
        if (usernameCount != null && usernameCount > 0) {
            throw new BusinessException(400, "用户名已存在");
        }

        // 邮箱唯一性校验
        Long emailCount = userMapper.selectCount(
                new LambdaQueryWrapper<User>().eq(User::getEmail, req.getEmail()));
        if (emailCount != null && emailCount > 0) {
            throw new BusinessException(400, "邮箱已被注册");
        }

        User user = new User();
        user.setUsername(req.getUsername());
        user.setNickname(req.getNickname());
        user.setEmail(req.getEmail());
        // 头像为空时使用默认值
        user.setAvatar(StringUtils.hasText(req.getAvatar()) ? req.getAvatar() : "");
        user.setPassword(passwordEncoder.encode(req.getPassword()));
        user.setGender("保密");
        user.setCreatedAt(LocalDateTime.now());

        userMapper.insert(user);
    }

    /**
     * 上传头像到 Minio，返回可访问 URL
     */
    @Override
    public String uploadAvatar(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(400, "请选择要上传的头像文件");
        }
        return minioUtils.upload(file, "avatar");
    }

    /**
     * 获取当前登录用户资料
     * 从 UserContext 取出 userId，查询完整用户信息返回
     */
    @Override
    public ProfileDTO getProfile() {
        Long userId = UserContext.getCurrentId();
        if (userId == null) {
            throw new BusinessException(401, "请重新登录");
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(404, "用户不存在");
        }
        return toProfileDTO(user);
    }

    /**
     * 更新用户资料（昵称、邮箱、头像）
     * 若邮箱变更，校验新邮箱是否已被其他用户占用
     */
    @Override
    public ProfileDTO updateProfile(UpdateProfileRequest req) {
        Long userId = UserContext.getCurrentId();
        if (userId == null) {
            throw new BusinessException(401, "请重新登录");
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(404, "用户不存在");
        }

        // 邮箱变更时校验唯一性
        if (StringUtils.hasText(req.getEmail()) && !req.getEmail().equals(user.getEmail())) {
            Long emailCount = userMapper.selectCount(
                    new LambdaQueryWrapper<User>()
                            .eq(User::getEmail, req.getEmail())
                            .ne(User::getId, userId));
            if (emailCount != null && emailCount > 0) {
                throw new BusinessException(400, "该邮箱已被其他用户使用");
            }
        }

        // 部分更新：仅更新非空字段
        User update = new User();
        update.setId(userId);
        if (StringUtils.hasText(req.getNickname())) {
            update.setNickname(req.getNickname());
        }
        if (StringUtils.hasText(req.getEmail())) {
            update.setEmail(req.getEmail());
        }
        if (StringUtils.hasText(req.getAvatar())) {
            update.setAvatar(req.getAvatar());
        }
        userMapper.updateById(update);

        // 返回更新后的完整资料
        User updated = userMapper.selectById(userId);
        return toProfileDTO(updated);
    }

    private UserInfoDTO toUserInfo(User user) {
        UserInfoDTO dto = new UserInfoDTO();
        dto.setId(user.getId());
        dto.setUsername(user.getUsername());
        dto.setEmail(user.getEmail());
        dto.setNickname(user.getNickname());
        dto.setAvatar(user.getAvatar());
        return dto;
    }

    private ProfileDTO toProfileDTO(User user) {
        ProfileDTO dto = new ProfileDTO();
        dto.setId(user.getId());
        dto.setUsername(user.getUsername());
        dto.setEmail(user.getEmail());
        dto.setNickname(user.getNickname());
        dto.setAvatar(user.getAvatar());
        dto.setPhone(user.getPhone());
        dto.setGender(user.getGender());
        dto.setBirthday(user.getBirthday());
        dto.setBio(user.getBio());
        dto.setCreatedAt(user.getCreatedAt());
        dto.setLastLoginAt(user.getLastLoginAt());
        return dto;
    }
}
