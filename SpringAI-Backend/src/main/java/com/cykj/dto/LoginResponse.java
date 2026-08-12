package com.cykj.dto;

import lombok.Data;

/**
 * 登录响应：JWT token + 用户基本信息
 */
@Data
public class LoginResponse {
    private String token;
    private UserInfoDTO userInfo;
}
