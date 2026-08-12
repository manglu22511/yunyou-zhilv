package com.cykj.service;

import com.cykj.dto.ChatMessageVO;
import com.cykj.dto.ChatSendResultVO;
import com.cykj.dto.ChatSessionVO;
import com.cykj.dto.ChatStreamResultVO;
import com.cykj.dto.PageResult;

import java.util.List;

/**
 * 聊天服务接口
 */
public interface ChatService {

    /**
     * 创建新会话
     * @param title 会话标题（可选，为空时自动生成）
     */
    ChatSessionVO createSession(String title);

    /**
     * 获取当前用户的会话列表（按创建时间倒序）
     */
    List<ChatSessionVO> getSessions();

    /**
     * 删除会话（含消息），校验归属
     */
    void deleteSession(String sessionId);

    /**
     * 分页获取会话消息（按时间倒序）
     */
    PageResult<ChatMessageVO> getMessages(String sessionId, int page, int size);

    /**
     * 发送用户消息，调用 Spring AI 生成回复，存入 Redis（传统同步完整输出）
     */
    ChatSendResultVO sendMessage(String sessionId, String message);

    /**
     * 流式发送消息，调用 Spring AI 生成回复并通过 SSE 逐段推送
     *
     * <p>与传统 sendMessage 的差异：
     * <ul>
     *   <li>sendMessage：等待大模型完整生成回复后一次性返回</li>
     *   <li>streamMessage：通过 {@link ChatStreamResultVO#getContentStream()} 实时返回文本片段，
     *       由 Controller 组装为标准 SSE 事件推送给前端</li>
     * </ul>
     */
    ChatStreamResultVO streamMessage(String sessionId, String message);

    /**
     * 清空会话消息（保留会话本身）
     */
    void clearMessages(String sessionId);
}
