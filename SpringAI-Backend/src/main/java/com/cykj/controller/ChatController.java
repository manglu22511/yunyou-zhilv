package com.cykj.controller;

import com.alibaba.fastjson.JSONObject;
import com.cykj.common.Result;
import com.cykj.dto.ChatMessageVO;
import com.cykj.dto.ChatSendResultVO;
import com.cykj.dto.ChatSessionVO;
import com.cykj.dto.ChatStreamResultVO;
import com.cykj.dto.PageResult;
import com.cykj.dto.SendMessageRequest;
import com.cykj.service.ChatService;
import com.cykj.service.impl.ChatServiceImpl;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 聊天控制器
 *
 * <p>提供 AI 聊天模块的 RESTful API，包括会话管理和消息收发：
 * <ul>
 *   <li>POST   /chat/session — 创建新会话</li>
 *   <li>GET    /chat/sessions — 获取会话列表</li>
 *   <li>DELETE /chat/session/{sessionId} — 删除会话</li>
 *   <li>GET    /chat/session/{sessionId}/messages — 分页获取消息</li>
 *   <li>POST   /chat/send — 发送消息并以 SSE 流式方式获取 AI 回复</li>
 *   <li>DELETE /chat/session/{sessionId}/messages — 清空消息</li>
 * </ul>
 *
 * <p>所有接口均需登录（由 LoginInterceptor 拦截校验）。除 /chat/send 返回 text/event-stream 外，
 * 其余接口返回统一响应体 Result&lt;T&gt;。
 *
 * @see ChatService
 * @see ChatServiceImpl
 */
@Slf4j
@RestController
@RequestMapping("/chat")
public class ChatController {

    @Autowired
    private ChatService chatService;

    /**
     * 创建新聊天会话
     *
     * @param body 请求体，可包含可选的 title 字段（会话标题）
     * @return Result&lt;ChatSessionVO&gt; 新创建的会话信息
     */
    @PostMapping("/session")
    public Result<ChatSessionVO> createSession(@RequestBody(required = false) Map<String, String> body) {
        String title = (body != null) ? body.get("title") : null;
        return Result.success(chatService.createSession(title));
    }

    /**
     * 获取当前用户的会话列表（按创建时间倒序）
     *
     * @return Result&lt;List&lt;ChatSessionVO&gt;&gt; 会话列表
     */
    @GetMapping("/sessions")
    public Result<List<ChatSessionVO>> getSessions() {
        return Result.success(chatService.getSessions());
    }

    /**
     * 删除会话（含所有消息）
     *
     * @param sessionId 要删除的会话 ID（路径参数）
     * @return Result&lt;Void&gt; 操作结果
     */
    @DeleteMapping("/session/{sessionId}")
    public Result<Void> deleteSession(@PathVariable String sessionId) {
        chatService.deleteSession(sessionId);
        return Result.success("会话已删除", null);
    }

    /**
     * 分页获取会话消息（按时间倒序，最新消息在前）
     *
     * @param sessionId 会话 ID（路径参数）
     * @param page      页码，默认 1
     * @param size      每页条数，默认 20
     * @return Result&lt;PageResult&lt;ChatMessageVO&gt;&gt; 分页消息列表
     */
    @GetMapping("/session/{sessionId}/messages")
    public Result<PageResult<ChatMessageVO>> getMessages(
            @PathVariable String sessionId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return Result.success(chatService.getMessages(sessionId, page, size));
    }

    /**
     * 发送消息并获取 AI 回复（传统同步完整输出实现，已注释保留用于对比）
     *
     * <p>原实现：后端调用 chatService.sendMessage() 阻塞等待大模型完整生成回复，
     * 一次性将完整内容包装为 Result&lt;ChatSendResultVO&gt; 返回给前端。
     * 前端需等待全部内容到达后才能渲染，等待时间较长时用户体验较差。
     */
    // @PostMapping("/send")
    // public Result<ChatSendResultVO> sendMessage(@Valid @RequestBody SendMessageRequest req) {
    //     return Result.success(chatService.sendMessage(req.getSessionId(), req.getMessage()));
    // }

    /**
     * 【SSE 流式输出改造】发送消息并以 Server-Sent Events 方式流式获取 AI 回复
     *
     * <p>改造说明：
     * <ul>
     *   <li>接口路径保持 /chat/send 不变，前端无需修改 URL</li>
     *   <li>produces = MediaType.TEXT_EVENT_STREAM_VALUE 声明返回 text/event-stream，符合 SSE 规范</li>
     *   <li>使用 SseEmitter 建立长连接，模型每生成一个片段立即推送给前端，实现逐字/逐段渲染</li>
     *   <li>服务端在流正常结束时将完整 AI 回复持久化到 Redis，保持与传统实现一致的数据落盘逻辑</li>
     * </ul>
     *
     * <p>SSE 事件格式（每条消息以 \n\n 结尾）：
     * <pre>
     * data: {"type":"chunk","content":"你好"}
     *
     * data: {"type":"chunk","content":"！"}
     *
     * data: {"type":"done","msgId":"...","timestamp":...}
     * </pre>
     *
     * <p>异常时推送：
     * <pre>
     * data: {"type":"error","message":"AI 回复生成失败"}
     * </pre>
     *
     * @param req 发送消息请求（含 sessionId 和 message）
     * @return SseEmitter SSE 长连接对象
     */
    @PostMapping(value = "/send", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter sendMessage(@Valid @RequestBody SendMessageRequest req) {
        // 创建无超时限制的 SseEmitter，避免大模型生成时间较长时连接被提前断开
        SseEmitter emitter = new SseEmitter(0L);

        // 持有 Flux 订阅句柄，当客户端断开或连接超时时主动取消后台模型生成，释放资源
        AtomicReference<Disposable> disposableRef = new AtomicReference<>();
        emitter.onCompletion(() -> disposeSafely(disposableRef.get()));
        emitter.onTimeout(() -> disposeSafely(disposableRef.get()));
        emitter.onError((e) -> disposeSafely(disposableRef.get()));

        try {
            // 调用流式服务，此时会同步完成用户消息保存、上下文加载等前置操作
            ChatStreamResultVO result = chatService.streamMessage(req.getSessionId(), req.getMessage());

            // 订阅 AI 回复片段流，将每个片段组装为标准 SSE 事件推送给前端
            Disposable disposable = result.getContentStream().subscribe(
                    chunk -> sendSseEvent(emitter, "chunk", chunk),
                    error -> {
                        log.error("SSE 流式回复异常", error);
                        if (sendSseEvent(emitter, "error", error.getMessage())) {
                            emitter.completeWithError(error);
                        }
                    },
                    () -> {
                        // 流正常完成：向前端推送 done 事件，携带 msgId 与 timestamp
                        JSONObject doneEvent = new JSONObject();
                        doneEvent.put("type", "done");
                        doneEvent.put("msgId", result.getMsgId());
                        doneEvent.put("timestamp", result.getTimestamp());
                        if (sendSseEvent(emitter, doneEvent.toJSONString())) {
                            emitter.complete();
                        }
                    }
            );
            disposableRef.set(disposable);
        } catch (Exception e) {
            log.error("建立 SSE 流失败", e);
            if (sendSseEvent(emitter, "error", e.getMessage())) {
                emitter.completeWithError(e);
            }
        }

        return emitter;
    }

    /**
     * 安全取消 Flux 订阅，避免客户端断开后模型继续生成造成资源浪费
     *
     * @param disposable Flux 订阅句柄，可能为 null
     */
    private void disposeSafely(Disposable disposable) {
        if (disposable != null && !disposable.isDisposed()) {
            disposable.dispose();
        }
    }

    /**
     * 发送 SSE 事件（data 字段为 JSON 字符串）
     *
     * @param emitter SseEmitter 对象
     * @param type    事件类型：chunk / error
     * @param payload 事件负载（chunk 时为文本片段，error 时为错误信息）
     * @return true 发送成功；false 发送失败且已尝试关闭 emitter
     */
    private boolean sendSseEvent(SseEmitter emitter, String type, String payload) {
        JSONObject event = new JSONObject();
        event.put("type", type);
        if ("chunk".equals(type)) {
            event.put("content", payload);
        } else if ("error".equals(type)) {
            event.put("message", payload);
        }
        return sendSseEvent(emitter, event.toJSONString());
    }

    /**
     * 发送 SSE 事件（data 字段为已构造好的 JSON 字符串）
     *
     * @param emitter   SseEmitter 对象
     * @param jsonData  data 字段内容
     * @return true 发送成功；false 发送失败且已尝试关闭 emitter
     */
    private boolean sendSseEvent(SseEmitter emitter, String jsonData) {
        try {
            emitter.send(SseEmitter.event().data(jsonData));
            return true;
        } catch (Exception e) {
            log.error("发送 SSE 事件失败: {}", e.getMessage(), e);
            try {
                emitter.completeWithError(e);
            } catch (Exception ex) {
                // emitter 可能已处于完成/关闭状态，忽略二次关闭异常
            }
            return false;
        }
    }

    /**
     * 清空会话消息（保留会话本身）
     *
     * @param sessionId 会话 ID（路径参数）
     * @return Result&lt;Void&gt; 操作结果
     */
    @DeleteMapping("/session/{sessionId}/messages")
    public Result<Void> clearMessages(@PathVariable String sessionId) {
        chatService.clearMessages(sessionId);
        return Result.success("消息已清空", null);
    }
}
