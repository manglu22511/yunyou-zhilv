package com.cykj.dto;

import lombok.Data;
import reactor.core.publisher.Flux;

/**
 * SSE 流式聊天返回结果封装
 *
 * <p>与传统 {@link ChatSendResultVO} 的区别：
 * <ul>
 *   <li>ChatSendResultVO：AI 内容已完整生成后一次性返回（content 为完整回复文本）</li>
 *   <li>ChatStreamResultVO：将 AI 回复拆分为多个文本片段，通过 {@link #contentStream} 流式推送，
 *       前端可逐字/逐段渲染；{@link #msgId} 和 {@link #timestamp} 用于最终消息持久化后的标识</li>
 * </ul>
 */
@Data
public class ChatStreamResultVO {

    /** AI 回复消息 ID（与最终存入 Redis 的 assistant 消息 msgId 一致） */
    private String msgId;

    /** 回复时间戳（毫秒，与最终存入 Redis 的 assistant 消息 timestamp 一致） */
    private Long timestamp;

    /** AI 回复文本片段流，每个元素为模型实时生成的一个内容片段 */
    private Flux<String> contentStream;
}
