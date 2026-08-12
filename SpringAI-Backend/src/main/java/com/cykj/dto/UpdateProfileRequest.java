package com.cykj.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 更新用户资料请求（部分更新，所有字段可选）
 * 用于 PUT /user/profile
 */
@Data
public class UpdateProfileRequest {
    @Size(max = 50, message = "昵称长度不能超过 50 个字符")
    private String nickname;

    @Email(message = "邮箱格式不正确")
    private String email;

    /** 头像 URL（由上传接口返回） */
    private String avatar;
}
