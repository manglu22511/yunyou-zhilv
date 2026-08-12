package com.cykj.dto;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 用户资料完整信息（脱敏，不含密码）
 * 用于 GET /user/profile 响应
 */
@Data
public class ProfileDTO {
    private Long id;
    private String username;
    private String email;
    private String nickname;
    private String avatar;
    private String phone;
    private String gender;
    private LocalDate birthday;
    private String bio;
    private LocalDateTime createdAt;
    private LocalDateTime lastLoginAt;
}
