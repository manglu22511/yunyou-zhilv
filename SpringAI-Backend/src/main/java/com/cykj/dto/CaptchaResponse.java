package com.cykj.dto;

import lombok.Data;

/**
 * 验证码响应：captchaId 用于登录时回传校验，img 为 base64 图片
 */
@Data
public class CaptchaResponse {
    private String captchaId;
    private String img;
}
