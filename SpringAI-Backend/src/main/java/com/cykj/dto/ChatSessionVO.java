package com.cykj.dto;

import lombok.Data;

/**
 * 聊天会话信息（视图对象）
 */
@Data
public class ChatSessionVO {

    /** 会话 ID */
    private String sessionId;

    /** 会话标题 */
    private String title;

    /** 创建时间（毫秒时间戳） */
    private Long createdAt;

    /** 最后更新时间（毫秒时间戳） */
    private Long updatedAt;

    /** 消息条数 */
    private Integer messageCount;
}
