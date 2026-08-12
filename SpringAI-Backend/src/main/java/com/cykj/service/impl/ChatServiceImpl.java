package com.cykj.service.impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.cykj.common.Constants;
import com.cykj.controller.ChatController;
import com.cykj.dto.ChatMessageVO;
import com.cykj.dto.ChatSendResultVO;
import com.cykj.dto.ChatSessionVO;
import com.cykj.dto.ChatStreamResultVO;
import com.cykj.dto.PageResult;
import com.cykj.exception.BusinessException;
import com.cykj.function.AmapRouteFunction;
import com.cykj.function.PlanQueryFunction;
import com.cykj.function.WeatherFunction;
import com.cykj.service.ChatService;
import com.cykj.util.UserContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import reactor.core.publisher.Flux;

/**
 * 聊天服务实现类
 *
 * <p>使用 Redis 存储聊天会话和消息数据，集成 Spring AI ChatClient 调用大模型生成回复。
 *
 * <p>Redis 存储结构设计：
 * <ul>
 *   <li><b>会话列表</b>：Sorted Set — key: chat:user:{userId}:sessions, value: sessionId, score: 创建时间戳</li>
 *   <li><b>会话元信息</b>：Hash — key: chat:session:{sessionId}:info, field: sessionId/userId/title/createdAt/updatedAt/messageCount</li>
 *   <li><b>会话消息</b>：Sorted Set — key: chat:session:{sessionId}:messages, value: 消息JSON, score: 时间戳</li>
 * </ul>
 *
 * <p>性能考虑：
 * <ul>
 *   <li>上下文加载限制为最近 20 条消息（CHAT_CONTEXT_SIZE），避免 Prompt 过长</li>
 *   <li>所有 Redis key 设置 7 天 TTL，自动清理过期数据</li>
 * </ul>
 *
 * @see ChatService
 * @see ChatController
 */
@Slf4j
@Service
public class ChatServiceImpl implements ChatService {

    /**
     * Redis 操作模板，用于存储会话和消息数据
     */
    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    @Autowired
    private VectorStore vectorStore;

    /**
     * Spring AI 聊天客户端，由 AiConfig 配置注入（含 defaultSystem 系统角色设定）
     * required = false：当 AI 服务不可用时，sendMessage 方法会返回降级提示
     */
    @Autowired(required = false)
    private ChatClient chatClient;


    private final WeatherFunction weatherFunction;

    /**
     * 旅行规划数据库查询工具，供大模型在对话中查询当前用户的历史规划记录
     */
    private final PlanQueryFunction planQueryFunction;

    /**
     * 高德地图路径规划工具，供大模型在对话中查询两点间的驾车/公交/步行/骑行路线
     */
    private final AmapRouteFunction amapRouteFunction;

    public ChatServiceImpl(WeatherFunction weatherFunction, PlanQueryFunction planQueryFunction,
                           AmapRouteFunction amapRouteFunction) {
        this.weatherFunction = weatherFunction;
        this.planQueryFunction = planQueryFunction;
        this.amapRouteFunction = amapRouteFunction;
    }

    /**
     * XSS 清理正则表达式
     * <p>用于 sanitize() 方法过滤用户输入中的危险内容，防止存储型 XSS 攻击。
     */
    // 匹配 <script> 标签及其内容（不区分大小写，支持跨行）
    private static final Pattern SCRIPT_PATTERN = Pattern.compile("<script[^>]*>.*?</script>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    // 匹配所有 HTML 标签（用于移除标签但保留文本内容）
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("<[^>]+>");
    // 匹配 HTML 事件属性（onclick、onerror、onload 等）
    private static final Pattern EVENT_ATTR_PATTERN = Pattern.compile("\\s*on\\w+\\s*=\\s*[\"'][^\"']*[\"']", Pattern.CASE_INSENSITIVE);

    // ==================== 会话管理 ====================

    /**
     * 创建新的聊天会话
     *
     * <p>生成唯一 sessionId，在 Redis 中创建会话元信息（Hash）和用户会话索引（Sorted Set）。
     * 会话标题默认为"新对话"，首条消息发送后自动更新为消息内容前 20 字符。
     *
     * @param title 会话标题，可为 null 或空（使用默认标题"新对话"）
     * @return ChatSessionVO 新创建的会话视图对象
     * @throws BusinessException 401 若用户未登录
     */
    @Override
    public ChatSessionVO createSession(String title) {
        Long userId = UserContext.getCurrentId();
        if (userId == null) throw new BusinessException(401, "请重新登录");

        String sessionId = UUID.randomUUID().toString().replace("-", "");
        long now = System.currentTimeMillis();

        // 会话元信息存入 Hash
        String infoKey = Constants.CHAT_SESSION_INFO_PREFIX + sessionId + Constants.CHAT_SESSION_INFO_SUFFIX;
        JSONObject info = new JSONObject();
        info.put("sessionId", sessionId);
        info.put("userId", userId.toString());
        info.put("title", (title != null && !title.isBlank()) ? sanitize(title) : "新对话");
        info.put("createdAt", now);
        info.put("updatedAt", now);
        info.put("messageCount", 0);
        redisTemplate.opsForHash().putAll(infoKey, info);
        redisTemplate.expire(infoKey, Constants.CHAT_TTL, TimeUnit.SECONDS);

        // 将 sessionId 加入用户的会话 Sorted Set（score = createdAt）
        String sessionsKey = Constants.CHAT_SESSIONS_PREFIX + userId + Constants.CHAT_SESSIONS_SUFFIX;
        redisTemplate.opsForZSet().add(sessionsKey, sessionId, now);
        redisTemplate.expire(sessionsKey, Constants.CHAT_TTL, TimeUnit.SECONDS);

        return toSessionVO(info);
    }

    /**
     * 获取当前用户的会话列表
     *
     * <p>从 Redis Sorted Set 中按创建时间倒序获取所有 sessionId，
     * 再逐个读取会话元信息 Hash，组装为 ChatSessionVO 列表返回。
     * 已过期的会话（Hash 不存在）会被自动跳过。
     *
     * @return List&lt;ChatSessionVO&gt; 会话列表，按创建时间倒序
     * @throws BusinessException 401 若用户未登录
     */
    @Override
    public List<ChatSessionVO> getSessions() {
        Long userId = UserContext.getCurrentId();
        if (userId == null) throw new BusinessException(401, "请重新登录");

        String sessionsKey = Constants.CHAT_SESSIONS_PREFIX + userId + Constants.CHAT_SESSIONS_SUFFIX;
        // 按 score（创建时间）倒序获取所有 sessionId
        Set<Object> sessionIds = redisTemplate.opsForZSet().reverseRange(sessionsKey, 0, -1);
        if (sessionIds == null || sessionIds.isEmpty()) {
            return Collections.emptyList();
        }

        List<ChatSessionVO> result = new ArrayList<>();
        for (Object sid : sessionIds) {
            String infoKey = Constants.CHAT_SESSION_INFO_PREFIX + sid + Constants.CHAT_SESSION_INFO_SUFFIX;
            Object raw = redisTemplate.opsForHash().get(infoKey, "sessionId");
            if (raw == null) continue; // 会话已过期

            JSONObject info = new JSONObject();
            // 从 Hash 中读取所有字段
            redisTemplate.opsForHash().entries(infoKey).forEach((k, v) -> info.put(k.toString(), v));
            if (info.isEmpty()) continue;

            result.add(toSessionVO(info));
        }
        return result;
    }

    /**
     * 删除会话及其所有消息
     *
     * <p>同时删除会话元信息 Hash、消息 Sorted Set，并从用户会话列表中移除。
     * 操作前校验会话归属权。
     *
     * @param sessionId 要删除的会话 ID
     * @throws BusinessException 401 若用户未登录
     * @throws BusinessException 404 若会话不存在或已过期
     * @throws BusinessException 403 若会话不属于当前用户
     */
    @Override
    public void deleteSession(String sessionId) {
        Long userId = UserContext.getCurrentId();
        if (userId == null) throw new BusinessException(401, "请重新登录");

        // 校验会话属于当前用户
        verifySessionOwnership(sessionId, userId);

        // 删除会话元信息 Hash
        String infoKey = Constants.CHAT_SESSION_INFO_PREFIX + sessionId + Constants.CHAT_SESSION_INFO_SUFFIX;
        redisTemplate.delete(infoKey);

        // 删除会话消息 Sorted Set
        String msgKey = Constants.CHAT_SESSION_MSG_PREFIX + sessionId + Constants.CHAT_SESSION_MSG_SUFFIX;
        redisTemplate.delete(msgKey);

        // 从用户会话列表中移除
        String sessionsKey = Constants.CHAT_SESSIONS_PREFIX + userId + Constants.CHAT_SESSIONS_SUFFIX;
        redisTemplate.opsForZSet().remove(sessionsKey, sessionId);
    }

    // ==================== 消息管理 ====================

    /**
     * 分页获取会话消息
     *
     * <p>从 Redis Sorted Set 中按时间倒序（最新消息在前）分页读取消息。
     * 使用 ZREVRANGE 实现高效分页，避免全量加载。
     *
     * @param sessionId 会话 ID
     * @param page      页码（从 1 开始）
     * @param size      每页条数
     * @return PageResult&lt;ChatMessageVO&gt; 分页结果，包含消息列表、总数、页码、每页条数
     * @throws BusinessException 401 若用户未登录
     * @throws BusinessException 404 若会话不存在或已过期
     */
    @Override
    public PageResult<ChatMessageVO> getMessages(String sessionId, int page, int size) {
        Long userId = UserContext.getCurrentId();
        if (userId == null) throw new BusinessException(401, "请重新登录");
        verifySessionOwnership(sessionId, userId);

        String msgKey = Constants.CHAT_SESSION_MSG_PREFIX + sessionId + Constants.CHAT_SESSION_MSG_SUFFIX;

        // 获取总条数
        Long total = redisTemplate.opsForZSet().zCard(msgKey);
        if (total == null) total = 0L;

        // 分页获取（ZREVRANGE 按 score 倒序，即最新消息在前）
        long start = (long) (page - 1) * size;
        long end = (long) page * size - 1;
        Set<Object> rawMessages = redisTemplate.opsForZSet().reverseRange(msgKey, start, end);

        List<ChatMessageVO> items = new ArrayList<>();
        if (rawMessages != null) {
            for (Object raw : rawMessages) {
                ChatMessageVO vo = parseMessage(raw.toString());
                if (vo != null) items.add(vo);
            }
        }

        return new PageResult<>(items, total, page, size);
    }

    /**
     * 发送消息并获取 AI 回复
     *
     * <p>完整处理流程：
     * <ol>
     *   <li>输入过滤（XSS 清理）</li>
     *   <li>存储用户消息到 Redis Sorted Set</li>
     *   <li>加载最近 N 条历史消息作为 AI 上下文</li>
     *   <li>调用 Spring AI ChatClient 生成回复</li>
     *   <li>存储 AI 回复到 Redis Sorted Set</li>
     *   <li>更新会话元信息（消息计数、更新时间）</li>
     *   <li>首条消息时自动更新会话标题</li>
     *   <li>刷新所有相关 key 的 TTL</li>
     * </ol>
     *
     * @param sessionId 会话 ID
     * @param message   用户消息内容
     * @return ChatSendResultVO AI 回复（含 msgId、content、timestamp）
     * @throws BusinessException 401 若用户未登录
     * @throws BusinessException 404 若会话不存在或已过期
     */
    @Override
    public ChatSendResultVO sendMessage(String sessionId, String message) {
        Long userId = UserContext.getCurrentId();
        if (userId == null) throw new BusinessException(401, "请重新登录");

        // 校验会话存在且属于当前用户
        verifySessionOwnership(sessionId, userId);

        String msgKey = Constants.CHAT_SESSION_MSG_PREFIX + sessionId + Constants.CHAT_SESSION_MSG_SUFFIX;
        String infoKey = Constants.CHAT_SESSION_INFO_PREFIX + sessionId + Constants.CHAT_SESSION_INFO_SUFFIX;
        long now = System.currentTimeMillis();

        // 1. 输入过滤
        String safeContent = sanitize(message);

        // 2. 构建并存储用户消息
        JSONObject userMsg = buildMessage("user", safeContent, now);
        redisTemplate.opsForZSet().add(msgKey, userMsg.toJSONString(), now);

        // 3. 加载上下文：最近 N 条消息
        List<Message> contextMessages = loadContextMessages(msgKey);

        // 4. 调用 Spring AI 生成回复
        String reply = generateReply(contextMessages, safeContent, userId);

        // 5. 存储 AI 回复
        long replyTime = System.currentTimeMillis();
        String replyMsgId = UUID.randomUUID().toString().replace("-", "");
        JSONObject assistantMsg = buildMessageWithId(replyMsgId, "assistant", reply, replyTime);
        redisTemplate.opsForZSet().add(msgKey, assistantMsg.toJSONString(), replyTime);

        // 6. 更新会话元信息
        redisTemplate.opsForHash().increment(infoKey, "messageCount", 2);
        redisTemplate.opsForHash().put(infoKey, "updatedAt", String.valueOf(replyTime));

        // 7. 如果是第一条消息，用用户消息内容更新会话标题
        Object countRaw = redisTemplate.opsForHash().get(infoKey, "messageCount");
        if (countRaw != null && "2".equals(countRaw.toString())) {
            // 第一条用户消息，截取前 20 个字符作为标题
            String autoTitle = safeContent.length() > 20 ? safeContent.substring(0, 20) + "..." : safeContent;
            redisTemplate.opsForHash().put(infoKey, "title", autoTitle);
        }

        // 8. 刷新所有相关 key 的 TTL
        refreshTTL(msgKey, infoKey, userId);

        // 返回 AI 回复
        ChatSendResultVO result = new ChatSendResultVO();
        result.setMsgId(replyMsgId);
        result.setContent(reply);
        result.setTimestamp(replyTime);
        return result;
    }

    /**
     * 【SSE 流式输出改造】发送消息并以流的形式返回 AI 回复片段
     *
     * <p>与传统 {@link #sendMessage(String, String)} 的实现对比：
     * <ul>
     *   <li>相同点：都需完成输入过滤、保存用户消息、加载历史上下文、调用 Spring AI、
     *       保存 AI 回复、更新会话元信息、刷新 TTL 等核心流程</li>
     *   <li>不同点：
     *     <ol>
     *       <li>调用方式：sendMessage 使用 chatClient.prompt()...call().content() 一次性获取完整回复；
     *           streamMessage 使用 chatClient.prompt()...stream().content() 获取 Flux&lt;String&gt; 流</li>
     *       <li>数据返回：sendMessage 将完整回复包装为 ChatSendResultVO 返回；
     *           streamMessage 通过 {@link ChatStreamResultVO#getContentStream()} 实时推送文本片段</li>
     *       <li>持久化时机：sendMessage 在拿到完整回复后立即存入 Redis；
     *           streamMessage 在流正常完成（doOnComplete）后拼装完整回复再存入 Redis</li>
     *     </ol>
     *   </li>
     * </ul>
     *
     * <p>为保证 ThreadLocal 中的 UserContext 在异步 SSE 连接期间仍然有效，
     * userId 在 Controller 线程中提前取出并作为局部变量传递，后续回调均不再依赖 UserContext。
     *
     * @param sessionId 会话 ID
     * @param message   用户消息内容
     * @return ChatStreamResultVO 包含 msgId、timestamp 和 AI 回复片段流
     */
    @Override
    public ChatStreamResultVO streamMessage(String sessionId, String message) {
        Long userId = UserContext.getCurrentId();
        if (userId == null) {
            throw new BusinessException(401, "请重新登录");
        }

        // 校验会话存在且属于当前用户（同步执行，此时仍在 Controller 线程，UserContext 有效）
        verifySessionOwnership(sessionId, userId);

        String msgKey = Constants.CHAT_SESSION_MSG_PREFIX + sessionId + Constants.CHAT_SESSION_MSG_SUFFIX;
        String infoKey = Constants.CHAT_SESSION_INFO_PREFIX + sessionId + Constants.CHAT_SESSION_INFO_SUFFIX;
        long now = System.currentTimeMillis();

        // 1. 输入过滤（与 sendMessage 完全一致）
        String safeContent = sanitize(message);

        // 2. 构建并存储用户消息（与 sendMessage 一致，确保用户消息先落库）
        JSONObject userMsg = buildMessage("user", safeContent, now);
        redisTemplate.opsForZSet().add(msgKey, userMsg.toJSONString(), now);

        // 3. 加载上下文：最近 N 条消息（与 sendMessage 一致）
        List<Message> contextMessages = loadContextMessages(msgKey);

        // 4. 流式调用 Spring AI 生成回复片段流；若模型未返回任何内容，则推送兜底提示
        Flux<String> stream = generateStream(contextMessages, safeContent, userId)
                .switchIfEmpty(Flux.just("AI 暂未返回内容"));

        // 5. 预生成 AI 回复的元信息，便于最终持久化与前端 done 事件对齐
        String replyMsgId = UUID.randomUUID().toString().replace("-", "");
        long replyTime = System.currentTimeMillis();
        StringBuilder fullReply = new StringBuilder();
        // 标记流是否因异常/取消终止（用于持久化时追加"已停止生成"标记）
        java.util.concurrent.atomic.AtomicBoolean abnormalTerminated = new java.util.concurrent.atomic.AtomicBoolean(false);

        // 6. 使用 doFinally 替代 doOnComplete，保证流被 dispose（用户点停止/客户端断开）时
        //    也能把已累积的内容持久化到 Redis，避免下次刷新丢失已显示给用户的部分内容。
        //    SignalType:
        //      - ON_COMPLETE：正常完成
        //      - ON_ERROR   ：Flux 抛出异常
        //      - CANCEL     ：被外部 dispose（如前端 abort、后端连接断开）
        Flux<String> decoratedStream = stream
                .doOnNext(chunk -> {
                    // 累积每个片段，用于最终一次性保存完整 AI 回复
                    fullReply.append(chunk);
                })
                .doFinally(signalType -> {
                    boolean isAbnormal = signalType == reactor.core.publisher.SignalType.ON_ERROR
                            || signalType == reactor.core.publisher.SignalType.CANCEL;
                    if (isAbnormal) {
                        abnormalTerminated.set(true);
                    }
                    // 拼装最终回复内容：若异常/取消，追加"已停止生成"标记
                    String reply = fullReply.length() > 0 ? fullReply.toString() : "AI 暂未返回内容";
                    if (isAbnormal && fullReply.length() > 0
                            && !reply.endsWith("（用户已停止生成）")
                            && !reply.endsWith("(用户已停止生成)")) {
                        reply = reply + "\n（用户已停止生成）";
                    }
                    JSONObject assistantMsg = buildMessageWithId(replyMsgId, "assistant", reply, replyTime);
                    redisTemplate.opsForZSet().add(msgKey, assistantMsg.toJSONString(), replyTime);

                    // 更新会话元信息（与 sendMessage 一致）
                    redisTemplate.opsForHash().increment(infoKey, "messageCount", 2);
                    redisTemplate.opsForHash().put(infoKey, "updatedAt", String.valueOf(replyTime));

                    // 首条消息时自动更新会话标题（与 sendMessage 一致）
                    Object countRaw = redisTemplate.opsForHash().get(infoKey, "messageCount");
                    if (countRaw != null && "2".equals(countRaw.toString())) {
                        String autoTitle = safeContent.length() > 20
                                ? safeContent.substring(0, 20) + "..."
                                : safeContent;
                        redisTemplate.opsForHash().put(infoKey, "title", autoTitle);
                    }

                    // 刷新所有相关 key 的 TTL（与 sendMessage 一致）
                    refreshTTL(msgKey, infoKey, userId);
                });

        ChatStreamResultVO result = new ChatStreamResultVO();
        result.setMsgId(replyMsgId);
        result.setTimestamp(replyTime);
        result.setContentStream(decoratedStream);
        return result;
    }

    /**
     * 调用 Spring AI ChatClient 以流式方式生成 AI 回复片段
     *
     * <p>与 {@link #generateReply(List, String, Long)} 的区别：
     * <ul>
     *   <li>generateReply 使用 .call().content()，阻塞等待完整文本后返回 String</li>
     *   <li>generateStream 使用 .stream().content()，返回 Flux&lt;String&gt;，
     *       模型每生成一个片段就会立即推送到订阅端</li>
     * </ul>
     *
     * <p>注册的工具（tools）说明：
     * <ul>
     *   <li>weatherFunction：查询指定城市天气（外部 API）</li>
     *   <li>planQueryFunction：查询当前用户的旅行规划记录（MySQL travel_plan 表）</li>
     * </ul>
     *
     * <p>通过 {@code .toolContext(Map.of("userId", userId))} 将 userId 注入到工具调用上下文，
     * 工具方法可通过 ToolContext 参数读取，避免依赖 UserContext ThreadLocal（异步线程失效）。
     *
     * @param historyMessages 历史对话消息列表（已按时间正序排列）
     * @param userMessage     当前用户消息内容（已经过 XSS 清理）
     * @param userId          当前登录用户 ID，用于传递给 PlanQueryFunction 做数据隔离
     * @return AI 生成的回复片段流，失败时返回包含降级提示的 Flux
     */
    private Flux<String> generateStream(List<Message> historyMessages, String userMessage, Long userId) {
        if (chatClient == null) {
            log.warn("ChatClient 未配置，返回默认回复");
            return Flux.just("AI 服务暂不可用，请稍后再试。");
        }
        try {
            // 历史上下文 + 当前用户消息（系统消息由 AiConfig.defaultSystem 自动注入）
            List<Message> allMessages = new ArrayList<>(historyMessages);
            allMessages.add(new UserMessage(userMessage));
            return chatClient.prompt()
                    .messages(allMessages)
                    .advisors(QuestionAnswerAdvisor.builder(vectorStore).build())
                    .tools(weatherFunction, planQueryFunction, amapRouteFunction)
                    .toolContext(Map.of(PlanQueryFunction.CTX_USER_ID, userId))
                    .stream()
                    .content()
                    .doOnNext(chunk -> System.out.print(chunk))
                    .doOnError(e -> log.error("AI 流式回复生成失败: {}", e.getMessage(), e));
        } catch (Exception e) {
            log.error("AI 流式回复生成失败: {}", e.getMessage(), e);
            return Flux.error(new BusinessException(500, "AI 回复生成失败，请稍后重试。"));
        }
    }

    /**
     * 清空会话消息（保留会话本身）
     *
     * <p>删除 Redis 中的消息 Sorted Set，重置会话元信息中的消息计数和更新时间。
     * 操作前校验会话归属权。
     *
     * @param sessionId 会话 ID
     * @throws BusinessException 401 若用户未登录
     * @throws BusinessException 404 若会话不存在或已过期
     * @throws BusinessException 403 若会话不属于当前用户
     */
    @Override
    public void clearMessages(String sessionId) {
        Long userId = UserContext.getCurrentId();
        if (userId == null) throw new BusinessException(401, "请重新登录");
        verifySessionOwnership(sessionId, userId);

        // 删除消息 Sorted Set
        String msgKey = Constants.CHAT_SESSION_MSG_PREFIX + sessionId + Constants.CHAT_SESSION_MSG_SUFFIX;
        redisTemplate.delete(msgKey);

        // 重置会话元信息
        String infoKey = Constants.CHAT_SESSION_INFO_PREFIX + sessionId + Constants.CHAT_SESSION_INFO_SUFFIX;
        redisTemplate.opsForHash().put(infoKey, "messageCount", 0);
        redisTemplate.opsForHash().put(infoKey, "updatedAt", System.currentTimeMillis());
    }

    // ==================== 内部工具方法 ====================

    /**
     * 校验会话存在且属于当前用户
     *
     * <p>从 Redis Hash 中读取会话的 userId 字段，与当前登录用户比对。
     * 会话不存在（Hash 已过期）返回 404，userId 不匹配返回 403。
     *
     * @param sessionId 会话 ID
     * @param userId    当前登录用户 ID
     * @throws BusinessException 404 若会话不存在或已过期
     * @throws BusinessException 403 若会话不属于当前用户
     */
    private void verifySessionOwnership(String sessionId, Long userId) {
        String infoKey = Constants.CHAT_SESSION_INFO_PREFIX + sessionId + Constants.CHAT_SESSION_INFO_SUFFIX;
        Object ownerUserId = redisTemplate.opsForHash().get(infoKey, "userId");
        if (ownerUserId == null) {
            throw new BusinessException(404, "会话不存在或已过期");
        }
        if (!ownerUserId.toString().equals(userId.toString())) {
            throw new BusinessException(403, "无权访问该会话");
        }
    }

    /**
     * 从 Redis Sorted Set 加载最近 N 条消息作为 AI 上下文
     *
     * <p>使用 ZREVRANGE 倒序取最近 CHAT_CONTEXT_SIZE(20) 条消息，
     * 然后反转为时间正序（符合对话时序），转换为 Spring AI Message 对象。
     *
     * @param msgKey Redis 消息 Sorted Set 的 key
     * @return List&lt;Message&gt; 按时间正序排列的消息列表（UserMessage / AssistantMessage）
     */
    private List<Message> loadContextMessages(String msgKey) {
        // 取最近 CHAT_CONTEXT_SIZE 条（倒序取，再反转为正序）
        Set<Object> rawSet = redisTemplate.opsForZSet().reverseRange(msgKey, 0, Constants.CHAT_CONTEXT_SIZE - 1);
        if (rawSet == null || rawSet.isEmpty()) {
            return new ArrayList<>();
        }

        List<Message> messages = new ArrayList<>();
        List<Object> rawList = new ArrayList<>(rawSet);
        Collections.reverse(rawList); // 反转为时间正序

        for (Object raw : rawList) {
            ChatMessageVO vo = parseMessage(raw.toString());
            if (vo == null) continue;
            if ("user".equals(vo.getRole())) {
                messages.add(new UserMessage(vo.getContent()));
            } else if ("assistant".equals(vo.getRole())) {
                messages.add(new AssistantMessage(vo.getContent()));
            }
        }
        return messages;
    }

    /**
     * 调用 Spring AI ChatClient 生成 AI 回复
     *
     * <p>系统角色消息（旅行助手"小爱"）由 AiConfig 中的 ChatClient.defaultSystem() 自动注入，
     * 此方法只需传入历史上下文和当前用户消息。
     * <p>异常时不抛出异常，而是返回友好的降级提示文本。
     *
     * <p>通过 {@code .toolContext(Map.of("userId", userId))} 将 userId 注入到工具调用上下文，
     * 供 PlanQueryFunction 读取做数据隔离，避免依赖 UserContext ThreadLocal（异步线程失效）。
     *
     * @param historyMessages 历史对话消息列表（已按时间正序排列）
     * @param userMessage     当前用户消息内容（已经过 XSS 清理）
     * @param userId          当前登录用户 ID
     * @return AI 生成的回复文本，失败时返回降级提示
     */
    private String generateReply(List<Message> historyMessages, String userMessage, Long userId) {
        if (chatClient == null) {
            log.warn("ChatClient 未配置，返回默认回复");
            return "AI 服务暂不可用，请稍后再试。";
        }
        try {
            // 历史上下文 + 当前用户消息（系统消息由 AiConfig.defaultSystem 自动注入）
            List<Message> allMessages = new ArrayList<>(historyMessages);
            allMessages.add(new UserMessage(userMessage));
            String content = chatClient.prompt()
                    .messages(allMessages)
                    .advisors(QuestionAnswerAdvisor.builder(vectorStore).build())
                    .tools(weatherFunction, planQueryFunction, amapRouteFunction)
                    .toolContext(Map.of(PlanQueryFunction.CTX_USER_ID, userId))
                    .call()
                    .content();
            System.out.println("大模型回复: " + content);
            return content;
        } catch (Exception e) {
            log.error("AI 回复生成失败: {}", e.getMessage(), e);
            return "AI 回复生成失败，请稍后重试。";
        }
    }

    /**
     * 输入过滤：去除 XSS 危险内容
     *
     * <p>处理步骤：
     * <ol>
     *   <li>移除 &lt;script&gt; 标签及其内容</li>
     *   <li>移除 on* 事件属性（onclick、onerror 等）</li>
     *   <li>移除其他 HTML 标签（保留标签间的纯文本内容）</li>
     *   <li>转义 &amp;、&lt;、&gt;、"、' 等危险字符</li>
     * </ol>
     *
     * @param input 用户输入的原始文本
     * @return 过滤后的安全文本
     */
    private String sanitize(String input) {
        if (input == null) return "";
        String result = input;
        // 移除 <script> 标签及内容
        result = SCRIPT_PATTERN.matcher(result).replaceAll("");
        // 移除 on* 事件属性
        result = EVENT_ATTR_PATTERN.matcher(result).replaceAll("");
        // 移除 HTML 标签（保留标签间的文本内容）
        result = HTML_TAG_PATTERN.matcher(result).replaceAll("");
        // 转义危险字符
        result = result.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#x27;");
        return result.trim();
    }

    /**
     * 构建消息 JSON 对象（自动生成 msgId）
     *
     * @param role      消息角色，"user" 或 "assistant"
     * @param content   消息内容
     * @param timestamp 消息时间戳（毫秒）
     * @return 包含 msgId、role、content、timestamp 的 JSONObject
     */
    private JSONObject buildMessage(String role, String content, long timestamp) {
        return buildMessageWithId(UUID.randomUUID().toString().replace("-", ""), role, content, timestamp);
    }

    /**
     * 构建消息 JSON 对象（指定 msgId）
     *
     * @param msgId     消息唯一标识（32位UUID，无连字符）
     * @param role      消息角色，"user" 或 "assistant"
     * @param content   消息内容
     * @param timestamp 消息时间戳（毫秒）
     * @return 包含 msgId、role、content、timestamp 的 JSONObject
     */
    private JSONObject buildMessageWithId(String msgId, String role, String content, long timestamp) {
        JSONObject msg = new JSONObject();
        msg.put("msgId", msgId);
        msg.put("role", role);
        msg.put("content", content);
        msg.put("timestamp", timestamp);
        return msg;
    }

    /**
     * 解析消息 JSON 字符串为 ChatMessageVO
     *
     * @param json 消息 JSON 字符串（含 msgId、role、content、timestamp）
     * @return ChatMessageVO 解析成功时返回，失败时返回 null（不会中断流程）
     */
    private ChatMessageVO parseMessage(String json) {
        try {
            JSONObject obj = JSON.parseObject(json);
            ChatMessageVO vo = new ChatMessageVO();
            vo.setMsgId(obj.getString("msgId"));
            vo.setRole(obj.getString("role"));
            vo.setContent(obj.getString("content"));
            vo.setTimestamp(obj.getLong("timestamp"));
            return vo;
        } catch (Exception e) {
            log.warn("解析消息 JSON 失败: {}", json, e);
            return null;
        }
    }

    /**
     * 将 Hash 中的会话信息转为 ChatSessionVO
     *
     * @param info 包含会话元信息的 JSONObject（sessionId、title、createdAt、updatedAt、messageCount）
     * @return ChatSessionVO 会话视图对象
     */
    private ChatSessionVO toSessionVO(JSONObject info) {
        ChatSessionVO vo = new ChatSessionVO();
        vo.setSessionId(info.getString("sessionId"));
        vo.setTitle(info.getString("title"));
        vo.setCreatedAt(info.getLong("createdAt"));
        vo.setUpdatedAt(info.getLong("updatedAt"));
        Object count = info.get("messageCount");
        vo.setMessageCount(count != null ? Integer.parseInt(count.toString()) : 0);
        return vo;
    }

    /**
     * 刷新所有相关 Redis key 的 TTL
     *
     * <p>每次发送消息后，刷新消息列表、会话元信息、用户会话索引三个 key 的过期时间，
     * 确保活跃会话不会因 TTL 到期而被自动清理。
     *
     * @param msgKey  消息 Sorted Set key
     * @param infoKey 会话元信息 Hash key
     * @param userId  当前用户 ID（用于定位会话索引 key）
     */
    private void refreshTTL(String msgKey, String infoKey, Long userId) {
        String sessionsKey = Constants.CHAT_SESSIONS_PREFIX + userId + Constants.CHAT_SESSIONS_SUFFIX;
        redisTemplate.expire(msgKey, Constants.CHAT_TTL, TimeUnit.SECONDS);
        redisTemplate.expire(infoKey, Constants.CHAT_TTL, TimeUnit.SECONDS);
        redisTemplate.expire(sessionsKey, Constants.CHAT_TTL, TimeUnit.SECONDS);
    }
}
