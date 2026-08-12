package com.cykj.dto;

import lombok.Data;

/**
 * 发送消息后的 AI 回复结果
 */
@Data
public class ChatSendResultVO {

    /** AI 回复消息 ID */
    private String msgId;

    /** AI 回复内容 */
    private String content;

    /** 回复时间戳（毫秒） */
    private Long timestamp;
}
