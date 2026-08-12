package com.cykj.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 注册请求
 */
@Data
public class RegisterRequest {
    @NotBlank(message = "请输入用户名")
    @Size(min = 3, max = 20, message = "用户名长度为 3-20 位")
    private String username;

    @NotBlank(message = "请输入账号昵称")
    @Size(max = 50, message = "昵称长度不能超过 50 个字符")
    private String nickname;

    @NotBlank(message = "请输入电子邮箱")
    @Email(message = "邮箱格式不正确")
    private String email;

    /** 头像 URL（由上传接口返回，可为空使用默认头像） */
    private String avatar;

    @NotBlank(message = "请输入密码")
    @Size(min = 6, max = 20, message = "密码长度为 6-20 位")
    private String password;
}
