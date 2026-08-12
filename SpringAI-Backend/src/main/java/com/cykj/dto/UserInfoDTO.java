package com.cykj.dto;

import lombok.Data;

/**
 * 用户信息（脱敏，不含密码）
 */
@Data
public class UserInfoDTO {
    private Long id;
    private String username;
    private String email;
    private String nickname;
    private String avatar;
}
