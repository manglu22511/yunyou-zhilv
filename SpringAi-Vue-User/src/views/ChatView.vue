<script setup>
import { ref, nextTick, watch, onMounted, computed } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { marked } from 'marked'
import DOMPurify from 'dompurify'
// import { createSession, getSessions, deleteSession, getMessages, sendMessage, clearMessages } from '../api/chat'
// 【SSE 流式输出改造】将 sendMessage 替换为 sendMessageStream，用于流式接收 AI 回复
import { createSession, getSessions, deleteSession, getMessages, sendMessageStream, clearMessages } from '../api/chat'

// 配置 marked：开启换行支持，关闭 mangle/headerIds，保持纯净输出
marked.setOptions({
  breaks: true,
  gfm: true,
})

// ========== 会话列表状态 ==========
const sessions = ref([])
const activeSessionId = ref(null)
const sessionsLoading = ref(false)
// 移动端：侧边栏是否展开
const sidebarVisible = ref(false)

// ========== 消息状态 ==========
const messages = ref([])
const input = ref('')
const loading = ref(false)
const messageListRef = ref(null)
// 分页状态
const messagePage = ref(1)
const messageTotal = ref(0)
const pageSize = 20
const loadingMore = ref(false)
const noMoreMessages = ref(false)
// 当前的 SSE 流控制器（用于实现"停止生成"功能）
const streamController = ref(null)

// ========== 时间格式化 ==========
function formatTime(date) {
  const d = date instanceof Date ? date : new Date(date)
  const h = String(d.getHours()).padStart(2, '0')
  const m = String(d.getMinutes()).padStart(2, '0')
  return `${h}:${m}`
}

function formatDate(ts) {
  const d = new Date(ts)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')} ${formatTime(d)}`
}

// ========== Markdown 渲染 ==========
// 将 AI 回复内容渲染为 HTML（仅 assistant 消息使用）
// 使用 DOMPurify 过滤 XSS，marked 默认会转义 HTML 字符，双重保险
function renderMarkdown(content) {
  if (!content) return ''
  const rawHtml = marked.parse(content)
  return DOMPurify.sanitize(rawHtml)
}

// ========== 会话管理 ==========

// 拉取会话列表
async function fetchSessions() {
  sessionsLoading.value = true
  try {
    const res = await getSessions()
    sessions.value = res?.data || res || []
  } catch {
    sessions.value = []
  } finally {
    sessionsLoading.value = false
  }
}

// 新建会话
async function handleCreateSession() {
  try {
    const res = await createSession('')
    const session = res?.data || res
    if (session?.sessionId) {
      sessions.value.unshift(session)
      await selectSession(session.sessionId)
      sidebarVisible.value = false
    }
  } catch {
    // 错误已由拦截器统一提示
  }
}

// 选择会话
async function selectSession(sessionId) {
  if (activeSessionId.value === sessionId) return
  activeSessionId.value = sessionId
  messages.value = []
  messagePage.value = 1
  noMoreMessages.value = false
  sidebarVisible.value = false
  await fetchMessages(sessionId, 1, true)
}

// 删除会话
async function handleDeleteSession(sessionId, event) {
  event?.stopPropagation()
  try {
    await ElMessageBox.confirm('确定要删除这个会话吗？删除后不可恢复。', '删除会话', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning',
    })
    await deleteSession(sessionId)
    sessions.value = sessions.value.filter(s => s.sessionId !== sessionId)
    if (activeSessionId.value === sessionId) {
      activeSessionId.value = null
      messages.value = []
    }
    ElMessage.success('会话已删除')
  } catch {
    // 用户取消或接口错误
  }
}

// 清空当前会话消息
async function handleClearMessages() {
  if (!activeSessionId.value) return
  try {
    await ElMessageBox.confirm('确定要清空当前会话的所有消息吗？', '清空消息', {
      confirmButtonText: '清空',
      cancelButtonText: '取消',
      type: 'warning',
    })
    await clearMessages(activeSessionId.value)
    messages.value = []
    messagePage.value = 1
    noMoreMessages.value = true
    // 更新会话列表中的 messageCount
    const session = sessions.value.find(s => s.sessionId === activeSessionId.value)
    if (session) session.messageCount = 0
    ElMessage.success('消息已清空')
  } catch {
    // 用户取消或接口错误
  }
}

// ========== 消息管理 ==========

// 拉取消息历史
async function fetchMessages(sessionId, page, replace = false) {
  if (!sessionId) return
  loadingMore.value = true
  try {
    const res = await getMessages(sessionId, page, pageSize)
    const data = res?.data || res
    const items = data?.items || []
    // 消息倒序返回（最新在前），需反转为正序用于显示
    const reversed = items.reverse()
    if (replace) {
      messages.value = reversed
    } else {
      // 加载更多：插入到列表头部
      messages.value = [...reversed, ...messages.value]
    }
    messageTotal.value = data?.total || 0
    noMoreMessages.value = items.length < pageSize

    // 如果是第一页且消息为空，显示欢迎语
    if (replace && messages.value.length === 0) {
      messages.value = [{
        role: 'assistant',
        content: '您好！我是 AI 旅行助手，可以帮您规划行程、推荐景点和美食，请问有什么可以帮您的？',
        time: formatTime(new Date()),
        isWelcome: true,
      }]
    }

    // 加载后滚动到底部（首次）或保持位置（加载更多）
    if (replace) {
      scrollToBottom()
    }
  } catch {
    if (replace) {
      messages.value = [{
        role: 'assistant',
        content: '您好！我是 AI 旅行助手，可以帮您规划行程、推荐景点和美食，请问有什么可以帮您的？',
        time: formatTime(new Date()),
        isWelcome: true,
      }]
    }
  } finally {
    loadingMore.value = false
  }
}

// 滚动到底部
function scrollToBottom() {
  nextTick(() => {
    const el = messageListRef.value
    if (el) el.scrollTop = el.scrollHeight
  })
}

// 监听消息变化自动滚动（仅新消息时）
watch(
  () => messages.value.length,
  (newLen, oldLen) => {
    if (newLen > oldLen) scrollToBottom()
  }
)

// ========== 发送消息 ==========

// 【传统同步完整输出实现，已注释保留用于与 SSE 流式实现对比】
// async function handleSend() {
//   const content = input.value.trim()
//   if (!content || loading.value) return

//   // 如果没有选中会话，先创建一个
//   if (!activeSessionId.value) {
//     await handleCreateSession()
//     if (!activeSessionId.value) return
//   }

//   // 1. 加入用户消息
//   messages.value.push({
//     role: 'user',
//     content,
//     time: formatTime(new Date()),
//   })

//   // 2. 清空输入框
//   input.value = ''

//   // 3. 添加 AI loading 气泡
//   loading.value = true
//   const loadingIndex = messages.value.length
//   messages.value.push({
//     role: 'assistant',
//     content: '',
//     time: formatTime(new Date()),
//     loading: true,
//   })

//   // 4. 调用接口（同步等待完整回复）
//   try {
//     const res = await sendMessage({ sessionId: activeSessionId.value, message: content })
//     const data = res?.data || res
//     messages.value[loadingIndex] = {
//       role: 'assistant',
//       content: data?.content || '（AI 暂未返回内容）',
//       time: data?.timestamp ? formatTime(data.timestamp) : formatTime(new Date()),
//       loading: false,
//     }
//     // 刷新会话列表（标题可能已更新）
//     fetchSessions()
//   } catch {
//     messages.value[loadingIndex] = {
//       role: 'assistant',
//       content: 'AI 回复失败，请重试',
//       time: formatTime(new Date()),
//       loading: false,
//       error: true,
//     }
//   } finally {
//     loading.value = false
//   }
// }

/**
 * 【SSE 流式输出改造】发送消息并流式渲染 AI 回复
 *
 * <p>与传统实现的差异：
 * <ul>
 *   <li>传统实现：调用 sendMessage() 一次性获取完整回复后整段渲染</li>
 *   <li>流式实现：调用 sendMessageStream() 建立 SSE 长连接，每收到 chunk 事件
 *       立即追加到 assistant 消息 content，实现逐字/逐段渲染效果</li>
 * </ul>
 */
async function handleSend() {
  const content = input.value.trim()
  if (!content || loading.value) return

  // 如果没有选中会话，先创建一个
  if (!activeSessionId.value) {
    await handleCreateSession()
    if (!activeSessionId.value) return
  }

  // 1. 加入用户消息
  messages.value.push({
    role: 'user',
    content,
    time: formatTime(new Date()),
  })

  // 2. 清空输入框
  input.value = ''

  // 3. 添加 AI loading 气泡
  loading.value = true
  const loadingIndex = messages.value.length
  messages.value.push({
    role: 'assistant',
    content: '',
    time: formatTime(new Date()),
    loading: true,
  })

  // 4. 调用 SSE 流式接口，保存返回的 abort 句柄到 streamController 以便"停止生成"使用
  const stream = sendMessageStream(
    { sessionId: activeSessionId.value, message: content },
    {
      // 每收到一个内容片段：取消 loading 状态并追加到当前 assistant 消息
      onChunk: (chunk) => {
        const msg = messages.value[loadingIndex]
        if (msg) {
          msg.loading = false
          msg.content += chunk
          // 动态滚动到底部，保证用户能看到最新输出
          scrollToBottom()
        }
      },
      // 流正常完成：更新最终时间戳并刷新会话列表（标题可能已更新）
      onDone: (data) => {
        const msg = messages.value[loadingIndex]
        if (msg) {
          msg.loading = false
          msg.time = data?.timestamp ? formatTime(data.timestamp) : formatTime(new Date())
        }
        fetchSessions()
      },
      // 异常：展示错误信息（AbortError 在 chat.js 内已吞掉，不会走到这里）
      onError: (error) => {
        const msg = messages.value[loadingIndex]
        if (msg) {
          msg.loading = false
          msg.content = error?.message || 'AI 回复失败，请重试'
          msg.error = true
        }
      },
    }
  )
  streamController.value = stream

  try {
    await stream.promise
  } catch {
    // onError 回调已处理界面展示，这里仅确保 loading 状态被重置
    const msg = messages.value[loadingIndex]
    if (msg && msg.loading) {
      msg.loading = false
      msg.content = msg.content || 'AI 回复失败，请重试'
      msg.error = true
    }
  } finally {
    loading.value = false
    streamController.value = null
  }
}

/**
 * 【停止生成】用户点击"停止生成"按钮时调用
 *
 * <p>实现要点：
 * <ol>
 *   <li>调用 sendMessageStream 返回的 abort() 中断 fetch 请求</li>
 *   <li>服务端 SseEmitter 触发 onCompletion 回调 → ChatController.disposeSafely → Flux.dispose</li>
 *   <li>Flux dispose 触发 ChatServiceImpl 中 doFinally(SignalType.CANCEL) → 已累积内容持久化到 Redis 并追加"（用户已停止生成）"标记</li>
 *   <li>前端当前 assistant 气泡置 loading=false、标记 stopped=true，便于后续渲染区分</li>
 * </ol>
 */
function handleStop() {
  if (streamController.value) {
    streamController.value.abort()
  }
  // 立即更新 UI 状态，无需等待后端回调
  const lastMsg = messages.value[messages.value.length - 1]
  if (lastMsg && lastMsg.role === 'assistant' && (lastMsg.loading || lastMsg.content)) {
    lastMsg.loading = false
    if (!lastMsg.content.endsWith('（已停止生成）') && !lastMsg.stopped) {
      lastMsg.content = (lastMsg.content || '') + '\n（已停止生成）'
    }
    lastMsg.stopped = true
  }
  loading.value = false
  streamController.value = null
}

// 键盘事件：Enter 发送，Shift+Enter 换行
function handleKeydown(e) {
  if (e.key === 'Enter' && !e.shiftKey) {
    e.preventDefault()
    handleSend()
  }
}

// 消息列表滚动事件：滚动到顶部时加载更多历史消息
function handleScroll() {
  const el = messageListRef.value
  if (!el || loadingMore.value || noMoreMessages.value) return
  if (el.scrollTop <= 10 && activeSessionId.value) {
    const prevHeight = el.scrollHeight
    messagePage.value++
    fetchMessages(activeSessionId.value, messagePage.value, false).then(() => {
      // 保持滚动位置
      nextTick(() => {
        el.scrollTop = el.scrollHeight - prevHeight
      })
    })
  }
}

// ========== 当前会话信息 ==========
const activeSession = computed(() => {
  return sessions.value.find(s => s.sessionId === activeSessionId.value)
})

// ========== 生命周期 ==========
onMounted(() => {
  fetchSessions()
})
</script>

<template>
  <div class="chat-layout">
    <!-- 左侧会话列表面板 -->
    <aside class="session-sidebar" :class="{ open: sidebarVisible }">
      <!-- 侧边栏头部 -->
      <div class="sidebar-header">
        <span class="sidebar-title">对话列表</span>
        <el-button type="primary" size="small" @click="handleCreateSession" class="new-chat-btn">
          + 新对话
        </el-button>
      </div>

      <!-- 会话列表 -->
      <div class="session-list" v-loading="sessionsLoading">
        <template v-if="sessions.length">
          <div
            v-for="session in sessions"
            :key="session.sessionId"
            :class="['session-item', { active: session.sessionId === activeSessionId }]"
            @click="selectSession(session.sessionId)"
          >
            <div class="session-info">
              <div class="session-title">{{ session.title || '新对话' }}</div>
              <div class="session-meta">
                <span class="session-count">{{ session.messageCount || 0 }} 条消息</span>
                <span class="session-time">{{ session.updatedAt ? formatDate(session.updatedAt) : '' }}</span>
              </div>
            </div>
            <el-button
              class="session-delete-btn"
              type="danger"
              :icon="'Delete'"
              size="small"
              plain
              @click="handleDeleteSession(session.sessionId, $event)"
            />
          </div>
        </template>
        <div v-else-if="!sessionsLoading" class="session-empty">
          <p>暂无对话</p>
          <p class="session-empty-hint">点击上方「新对话」开始聊天</p>
        </div>
      </div>
    </aside>

    <!-- 移动端遮罩层 -->
    <div
      v-if="sidebarVisible"
      class="sidebar-overlay"
      @click="sidebarVisible = false"
    ></div>

    <!-- 右侧聊天区 -->
    <div class="chat-main">
      <!-- 顶部标题栏 -->
      <header class="chat-header">
        <div class="chat-header-left">
          <el-button
            class="mobile-menu-btn"
            :icon="'Operation'"
            size="small"
            @click="sidebarVisible = !sidebarVisible"
          />
          <div class="chat-header-info">
            <div class="chat-header-title">
              <el-icon class="chat-header-icon"><ChatDotRound /></el-icon>
              <span>{{ activeSession?.title || 'AI 旅行助手' }}</span>
            </div>
            <p class="chat-header-desc">规划行程 · 推荐景点 · 寻味美食，随时为您服务</p>
          </div>
        </div>
        <div class="chat-header-actions" v-if="activeSessionId">
          <el-button size="small" @click="handleClearMessages">清空消息</el-button>
        </div>
      </header>

      <!-- 消息列表区 -->
      <div
        ref="messageListRef"
        class="message-list"
        @scroll="handleScroll"
      >
        <!-- 加载更多提示 -->
        <div v-if="loadingMore" class="load-more-tip">加载中...</div>
        <div v-else-if="!noMoreMessages && messages.length > 0 && activeSessionId" class="load-more-tip">
          上滑加载更多历史消息
        </div>

        <div
          v-for="(msg, idx) in messages"
          :key="idx"
          class="message-row"
          :class="msg.role === 'user' ? 'is-user' : 'is-assistant'"
        >
          <el-avatar v-if="msg.role === 'assistant'" :size="36" class="ai-avatar">AI</el-avatar>

          <div class="bubble-wrap">
            <div v-if="msg.loading" class="bubble assistant-bubble loading-bubble">
              <span class="dot"></span>
              <span class="dot"></span>
              <span class="dot"></span>
              <span class="loading-text">AI 正在思考...</span>
            </div>
            <div
              v-else
              class="bubble"
              :class="[msg.role === 'user' ? 'user-bubble' : 'assistant-bubble', msg.role === 'assistant' ? 'markdown-body' : '']"
              :style="msg.error ? { color: 'var(--color-danger)' } : null"
            >
              <span v-if="msg.role === 'user'">{{ msg.content }}</span>
              <div v-else class="markdown-content" v-html="renderMarkdown(msg.content)"></div>
            </div>
            <div class="message-time">{{ msg.time }}</div>
          </div>
        </div>
      </div>

      <!-- 底部输入区 -->
      <footer class="input-area">
        <el-input
          v-model="input"
          type="textarea"
          :rows="2"
          resize="none"
          placeholder="输入您的问题，按 Enter 发送，Shift+Enter 换行"
          @keydown="handleKeydown"
        />
        <!--
          右下角按钮：根据 loading 状态在"发送"和"停止生成"之间切换
          loading=false：发送按钮（蓝色）
          loading=true ：停止生成按钮（红色），点击后调用 handleStop 中断 SSE 流
        -->
        <el-button
          :type="loading ? 'danger' : 'primary'"
          :icon="loading ? 'VideoPause' : 'Promotion'"
          :disabled="!loading && !input.trim()"
          @click="loading ? handleStop() : handleSend()"
        >
          {{ loading ? '停止生成' : '发送' }}
        </el-button>
      </footer>
    </div>
  </div>
</template>

<style scoped>
.chat-layout {
  display: flex;
  height: 100%;
  min-height: 0;
  background-color: var(--color-bg-page);
}

/* ========== 左侧会话列表 ========== */
.session-sidebar {
  width: 280px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  background: var(--color-bg-card);
  border-right: 1px solid var(--color-border);
}

.sidebar-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: var(--spacing-md) var(--spacing-md);
  border-bottom: 1px solid var(--color-border);
}

.sidebar-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--color-text-primary);
}

.session-list {
  flex: 1;
  overflow-y: auto;
  padding: var(--spacing-xs);
  min-height: 0;
}

.session-item {
  display: flex;
  align-items: center;
  gap: var(--spacing-sm);
  padding: var(--spacing-sm) var(--spacing-md);
  border-radius: var(--radius-md);
  cursor: pointer;
  transition: all 0.2s ease;
  margin-bottom: 2px;
}

.session-item:hover {
  background-color: rgba(79, 140, 255, 0.06);
}

.session-item.active {
  background-color: rgba(79, 140, 255, 0.1);
  border-left: 3px solid var(--color-primary);
}

.session-info {
  flex: 1;
  min-width: 0;
}

.session-title {
  font-size: 14px;
  font-weight: 500;
  color: var(--color-text-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.session-meta {
  display: flex;
  align-items: center;
  gap: var(--spacing-sm);
  margin-top: 2px;
}

.session-count {
  font-size: 12px;
  color: var(--color-text-secondary);
}

.session-time {
  font-size: 12px;
  color: var(--color-text-secondary);
}

.session-delete-btn {
  flex-shrink: 0;
  opacity: 0;
  transition: opacity 0.2s ease;
}

.session-item:hover .session-delete-btn {
  opacity: 1;
}

.session-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: var(--spacing-xl);
  color: var(--color-text-secondary);
  font-size: 14px;
}

.session-empty-hint {
  margin-top: var(--spacing-xs);
  font-size: 13px;
  color: var(--color-text-secondary);
}

/* ========== 右侧聊天区 ========== */
.chat-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-width: 0;
  height: 100%;
}

.chat-header {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: var(--spacing-sm) var(--spacing-lg);
  background-color: var(--color-bg-card);
  border-bottom: 1px solid var(--color-border);
}

.chat-header-left {
  display: flex;
  align-items: center;
  gap: var(--spacing-sm);
  min-width: 0;
}

.mobile-menu-btn {
  display: none;
}

.chat-header-info {
  min-width: 0;
}

.chat-header-title {
  display: flex;
  align-items: center;
  gap: var(--spacing-xs);
  font-size: 16px;
  font-weight: 600;
  color: var(--color-text-primary);
}

.chat-header-icon {
  font-size: 20px;
  color: var(--color-primary);
}

.chat-header-desc {
  margin-top: 2px;
  font-size: 13px;
  color: var(--color-text-secondary);
}

.chat-header-actions {
  flex-shrink: 0;
}

/* 消息列表区 */
.message-list {
  flex: 1;
  overflow-y: auto;
  padding: var(--spacing-lg);
  display: flex;
  flex-direction: column;
  gap: var(--spacing-md);
  min-height: 0;
}

.load-more-tip {
  text-align: center;
  font-size: 13px;
  color: var(--color-text-secondary);
  padding: var(--spacing-sm) 0;
}

.message-row {
  display: flex;
  align-items: flex-start;
  gap: var(--spacing-sm);
}

.message-row.is-user {
  flex-direction: row-reverse;
}

.bubble-wrap {
  display: flex;
  flex-direction: column;
  max-width: 70%;
}

.is-user .bubble-wrap {
  align-items: flex-end;
}

.is-assistant .bubble-wrap {
  align-items: flex-start;
}

.ai-avatar {
  flex-shrink: 0;
  background-color: var(--color-primary);
  color: #ffffff;
  font-size: 13px;
  font-weight: 600;
}

.bubble {
  padding: 10px 14px;
  font-size: 14px;
  line-height: 1.6;
  word-break: break-word;
  box-shadow: var(--shadow-sm);
}

.user-bubble {
  background-color: var(--color-primary);
  color: #ffffff;
  border-radius: var(--radius-lg) var(--radius-sm) var(--radius-lg) var(--radius-lg);
}

.assistant-bubble {
  background-color: var(--color-bg-card);
  color: var(--color-text-primary);
  border-radius: var(--radius-sm) var(--radius-lg) var(--radius-lg) var(--radius-lg);
}

.loading-bubble {
  display: flex;
  align-items: center;
  gap: 6px;
}

.loading-text {
  font-size: 13px;
  color: var(--color-text-secondary);
  margin-left: 4px;
}

.dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background-color: var(--color-text-secondary);
  animation: dot-bounce 1.2s infinite ease-in-out;
}

.dot:nth-child(2) {
  animation-delay: 0.2s;
}

.dot:nth-child(3) {
  animation-delay: 0.4s;
}

@keyframes dot-bounce {
  0%, 60%, 100% {
    transform: translateY(0);
    opacity: 0.5;
  }
  30% {
    transform: translateY(-6px);
    opacity: 1;
  }
}

.message-time {
  margin-top: 4px;
  font-size: 12px;
  color: var(--color-text-secondary);
}

/* ========== AI 回复 Markdown 排版 ========== */
.markdown-body {
  /* 让代码块/表格不撑破气泡宽度 */
  word-break: break-word;
  overflow-wrap: anywhere;
}

.markdown-content {
  font-size: 14px;
  line-height: 1.7;
  color: var(--color-text-primary);
}

/* 段落间距 */
.markdown-content :deep(p) {
  margin: 0 0 8px;
}
.markdown-content :deep(p:last-child) {
  margin-bottom: 0;
}

/* 标题 */
.markdown-content :deep(h1),
.markdown-content :deep(h2),
.markdown-content :deep(h3),
.markdown-content :deep(h4) {
  margin: 12px 0 6px;
  font-weight: 600;
  line-height: 1.4;
}
.markdown-content :deep(h1) { font-size: 18px; }
.markdown-content :deep(h2) { font-size: 16px; }
.markdown-content :deep(h3),
.markdown-content :deep(h4) { font-size: 15px; }
.markdown-content :deep(h1:first-child),
.markdown-content :deep(h2:first-child),
.markdown-content :deep(h3:first-child),
.markdown-content :deep(h4:first-child) {
  margin-top: 0;
}

/* 加粗 / 斜体 */
.markdown-content :deep(strong) {
  font-weight: 600;
  color: var(--color-text-primary);
}
.markdown-content :deep(em) {
  font-style: italic;
}

/* 列表 */
.markdown-content :deep(ul),
.markdown-content :deep(ol) {
  margin: 6px 0 8px;
  padding-left: 22px;
}
.markdown-content :deep(li) {
  margin: 2px 0;
}
.markdown-content :deep(li > p) {
  margin: 0;
}

/* 引用 */
.markdown-content :deep(blockquote) {
  margin: 6px 0;
  padding: 4px 10px;
  border-left: 3px solid var(--color-primary);
  background: rgba(79, 140, 255, 0.06);
  color: var(--color-text-secondary);
  border-radius: 0 var(--radius-sm) var(--radius-sm) 0;
}

/* 行内代码 */
.markdown-content :deep(code) {
  padding: 1px 6px;
  font-size: 13px;
  background: rgba(0, 0, 0, 0.06);
  border-radius: 4px;
  font-family: 'SFMono-Regular', Consolas, 'Liberation Mono', Menlo, monospace;
}

/* 代码块 */
.markdown-content :deep(pre) {
  margin: 6px 0;
  padding: 10px 12px;
  background: #1e1e1e;
  color: #eaeaea;
  border-radius: var(--radius-sm);
  overflow-x: auto;
  font-size: 13px;
  line-height: 1.5;
}
.markdown-content :deep(pre code) {
  padding: 0;
  background: transparent;
  color: inherit;
  font-size: inherit;
}

/* 表格 */
.markdown-content :deep(table) {
  border-collapse: collapse;
  margin: 8px 0;
  width: 100%;
  font-size: 13px;
  display: block;
  overflow-x: auto;
}
.markdown-content :deep(th),
.markdown-content :deep(td) {
  border: 1px solid var(--color-border);
  padding: 6px 10px;
  text-align: left;
  white-space: nowrap;
}
.markdown-content :deep(th) {
  background: rgba(79, 140, 255, 0.08);
  font-weight: 600;
}

/* 分隔线 */
.markdown-content :deep(hr) {
  border: none;
  border-top: 1px solid var(--color-border);
  margin: 10px 0;
}

/* 链接 */
.markdown-content :deep(a) {
  color: var(--color-primary);
  text-decoration: none;
}
.markdown-content :deep(a:hover) {
  text-decoration: underline;
}

/* 底部输入区 */
.input-area {
  flex-shrink: 0;
  display: flex;
  align-items: flex-end;
  gap: var(--spacing-sm);
  padding: var(--spacing-md);
  background-color: var(--color-bg-card);
  border-top: 1px solid var(--color-border);
}

.input-area :deep(.el-textarea__inner) {
  border-radius: var(--radius-md);
  font-family: inherit;
  font-size: 14px;
  line-height: 1.6;
  padding: 8px 12px;
}

.input-area .el-button {
  height: 60px;
  flex-shrink: 0;
}

/* ========== 响应式 ========== */
.sidebar-overlay {
  display: none;
}

@media (max-width: 767px) {
  .session-sidebar {
    position: fixed;
    left: 0;
    top: 0;
    bottom: 0;
    z-index: 200;
    transform: translateX(-100%);
    transition: transform 0.3s ease;
    box-shadow: 4px 0 16px rgba(0, 0, 0, 0.1);
  }

  .session-sidebar.open {
    transform: translateX(0);
  }

  .sidebar-overlay {
    display: block;
    position: fixed;
    inset: 0;
    background: rgba(0, 0, 0, 0.3);
    z-index: 199;
  }

  .mobile-menu-btn {
    display: inline-flex;
  }

  .chat-header {
    padding: var(--spacing-sm) var(--spacing-md);
  }

  .chat-header-desc {
    display: none;
  }

  .message-list {
    padding: var(--spacing-md);
  }

  .bubble-wrap {
    max-width: 85%;
  }
}
</style>
