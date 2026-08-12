package com.cykj.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 发送聊天消息请求
 */
@Data
public class SendMessageRequest {

    /** 会话 ID */
    @NotBlank(message = "会话ID不能为空")
    private String sessionId;

    /** 消息内容 */
    @NotBlank(message = "消息内容不能为空")
    @Size(max = 2000, message = "消息长度不能超过 2000 个字符")
    private String message;
}
