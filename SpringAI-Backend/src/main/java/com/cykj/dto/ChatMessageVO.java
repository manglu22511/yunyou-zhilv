package com.cykj.dto;

import lombok.Data;

/**
 * 聊天消息（视图对象）
 */
@Data
public class ChatMessageVO {

    /** 消息 ID */
    private String msgId;

    /** 发送方：user 或 assistant */
    private String role;

    /** 消息内容 */
    private String content;

    /** 时间戳（毫秒） */
    private Long timestamp;
}
