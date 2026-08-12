package com.cykj.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 用户实体，对应 user 表
 */
@Data
@TableName("user")
public class User {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String username;
    private String password;
    private String email;
    private String nickname;
    private String avatar;
    private String phone;
    private String gender;
    private LocalDate birthday;
    private String bio;
    private LocalDateTime createdAt;
    private LocalDateTime lastLoginAt;

    /** 逻辑删除字段：0 未删，1 已删 */
    @TableLogic
    @TableField("deleted")
    private Integer deleted;
}
