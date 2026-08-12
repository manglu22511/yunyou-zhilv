package com.cykj.controller;

import com.cykj.common.Result;
import com.cykj.dto.ProfileDTO;
import com.cykj.dto.UpdateProfileRequest;
import com.cykj.service.UserService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 用户控制器
 */
@RestController
@RequestMapping("/user")
public class UserController {

    @Autowired
    private UserService userService;

    /**
     * 头像上传：将头像文件存储到 Minio，返回可访问 URL
     * 注册/资料编辑流程中前端先调用此接口获取 URL，再连同其他数据提交
     */
    @PostMapping("/upload/avatar")
    public Result<String> uploadAvatar(@RequestParam("file") MultipartFile file) {
        return Result.success(userService.uploadAvatar(file));
    }

    /**
     * 获取当前登录用户资料
     */
    @GetMapping("/profile")
    public Result<ProfileDTO> getProfile() {
        return Result.success(userService.getProfile());
    }

    /**
     * 更新用户资料（昵称、邮箱、头像）
     * 邮箱变更时后端校验唯一性
     */
    @PutMapping("/profile")
    public Result<ProfileDTO> updateProfile(@Valid @RequestBody UpdateProfileRequest req) {
        return Result.success("资料更新成功", userService.updateProfile(req));
    }
}
