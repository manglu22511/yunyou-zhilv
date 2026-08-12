<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { useUserStore } from '../stores/user'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

// 导航项：图标使用全局注册的 Element Plus 图标组件名
const navItems = [
  { path: '/plan', label: '规划', icon: 'Document' },
  { path: '/checklist', label: '规划结果', icon: 'List' },
  { path: '/chat', label: '和Ai对话', icon: 'ChatDotRound' },
  { path: '/user', label: '用户中心', icon: 'User' },
]

// 当前页面标题（取自路由 meta.title）
const pageTitle = computed(() => route.meta.title || '')

// 退出登录
async function handleLogout() {
  try {
    await ElMessageBox.confirm('确定要退出登录吗？', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning',
    })
    userStore.logout()
    router.push('/login')
  } catch {
    // 用户取消，不做处理
  }
}
</script>

<template>
  <div class="layout">
    <!-- 左侧竖向导航栏（桌面端） -->
    <aside class="sidebar">
      <div class="brand">
        <el-icon class="brand-icon"><Position /></el-icon>
        <span class="brand-text">智能旅行助手</span>
      </div>
      <nav class="nav">
        <router-link
          v-for="item in navItems"
          :key="item.path"
          :to="item.path"
          class="nav-item"
        >
          <span class="nav-indicator"></span>
          <component :is="item.icon" class="nav-icon" />
          <span class="nav-label">{{ item.label }}</span>
        </router-link>
      </nav>
      <div class="sidebar-footer">
        <div class="user-card">
          <el-avatar :size="36" class="user-avatar" :src="userStore.userInfo?.avatar || '/avatar.png'"></el-avatar>
          <div class="user-info">
            <div class="user-name">{{ userStore.userInfo?.nickname || userStore.userInfo?.username || '用户' }}</div>
            <div class="user-email">{{ userStore.userInfo?.email || '' }}</div>
          </div>
        </div>
      </div>
    </aside>

    <!-- 主区域 -->
    <div class="main">
      <!-- 顶部栏 -->
      <header class="topbar">
        <div class="topbar-left">
          <span class="app-name">智能旅行助手</span>
          <span class="title-divider" v-if="pageTitle">/</span>
          <h1 class="page-title">{{ pageTitle }}</h1>
        </div>
        <div class="topbar-right">
          <el-button type="danger" plain size="small" @click="handleLogout">退出登录</el-button>
        </div>
      </header>

      <!-- 内容区：带过渡动画 -->
      <main class="content">
        <router-view v-slot="{ Component }">
          <transition name="fade" mode="out-in">
            <component :is="Component" />
          </transition>
        </router-view>
      </main>
    </div>

    <!-- 移动端底部 tabbar -->
    <nav class="tabbar">
      <router-link
        v-for="item in navItems"
        :key="item.path"
        :to="item.path"
        class="tabbar-item"
      >
        <component :is="item.icon" class="tabbar-icon" />
        <span class="tabbar-label">{{ item.label }}</span>
      </router-link>
    </nav>
  </div>
</template>

<style scoped>
.layout {
  display: flex;
  height: 100%;
  width: 100%;
}

/* 侧边栏（桌面端） */
.sidebar {
  width: 220px;
  flex-shrink: 0;
  background: linear-gradient(180deg, #ffffff 0%, #f8fafc 100%);
  border-right: 1px solid var(--color-border);
  display: flex;
  flex-direction: column;
  padding: var(--spacing-lg) var(--spacing-md);
  box-shadow: 2px 0 8px rgba(0, 0,0,0.02);
}

/* 品牌区 */
.brand {
  display: flex;
  align-items: center;
  gap: var(--spacing-sm);
  padding: 0 var(--spacing-sm) var(--spacing-lg);
  margin-bottom: var(--spacing-md);
  border-bottom: 1px solid var(--color-border);
}

.brand-icon {
  width: 22px;
  height: 22px;
  font-size: 22px;
  color: var(--color-primary);
  flex-shrink: 0;
}

.brand-icon svg {
  width: 100%;
  height: 100%;
}

.brand-text {
  font-size: 17px;
  font-weight: 600;
  color: var(--color-text-primary);
  white-space: nowrap;
  letter-spacing: 0.5px;
}

/* 导航 */
.nav {
  display: flex;
  flex-direction: column;
  gap: 6px;
  flex: 1;
}

.nav-item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px var(--spacing-md);
  border-radius: var(--radius-md);
  color: var(--color-text-regular);
  font-size: 14px;
  font-weight: 500;
  transition: all 0.25s ease;
  overflow: hidden;
}

.nav-item:hover {
  background-color: rgba(79, 140, 255, 0.06);
  color: var(--color-primary);
  transform: translateX(2px);
}

/* 左侧选中指示条 */
.nav-indicator {
  position: absolute;
  left: 0;
  top: 50%;
  transform: translateY(-50%) scaleY(0);
  width: 3px;
  height: 60%;
  background-color: var(--color-primary);
  border-radius: 0 3px 3px 0;
  transition: transform 0.25s ease;
}

/* 选中态：浅色背景 + 主色文字 + 左侧指示条 */
.nav-item.router-link-active {
  background-color: rgba(79, 140, 255, 0.1);
  color: var(--color-primary);
  font-weight: 600;
}

.nav-item.router-link-active .nav-indicator {
  transform: translateY(-50%) scaleY(1);
}

.nav-item.router-link-active .nav-icon {
  transform: scale(1.05);
}

/* 图标容器：固定 20x20，防止 Element Plus SVG 图标撑大 */
.nav-icon {
  width: 18px;
  height: 18px;
  font-size: 18px;
  flex-shrink: 0;
  transition: transform 0.25s ease;
}

.nav-icon svg {
  width: 100%;
  height: 100%;
}

.nav-label {
  white-space: nowrap;
}

/* 侧边栏底部用户卡片 */
.sidebar-footer {
  padding-top: var(--spacing-md);
  border-top: 1px solid var(--color-border);
}

.user-card {
  display: flex;
  align-items: center;
  gap: var(--spacing-sm);
  padding: var(--spacing-sm);
  border-radius: var(--radius-md);
  background-color: var(--color-bg-page);
}

.user-avatar {
  background-color: var(--color-primary);
  color: #ffffff;
  font-size: 13px;
  flex-shrink: 0;
}

.user-info {
  min-width: 0;
  flex: 1;
}

.user-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.user-email {
  font-size: 11px;
  color: var(--color-text-secondary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* 主区域 */
.main {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-width: 0;
  height: 100%;
}

.topbar {
  height: 60px;
  flex-shrink: 0;
  background-color: var(--color-bg-card);
  border-bottom: 1px solid var(--color-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 var(--spacing-lg);
  box-shadow: 0 1px 3px rgba(0,0,0,0.02);
}

.topbar-left {
  display: flex;
  align-items: center;
  gap: var(--spacing-sm);
  min-width: 0;
}

.app-name {
  font-size: 14px;
  color: var(--color-text-secondary);
  white-space: nowrap;
}

.title-divider {
  color: var(--color-text-secondary);
}

.page-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--color-text-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.topbar-right {
  display: flex;
  align-items: center;
  gap: var(--spacing-md);
}

.content {
  flex: 1;
  overflow: auto;
  padding: var(--spacing-lg);
}

/* 移动端底部 tabbar（默认隐藏，桌面端不显示） */
.tabbar {
  display: none;
}

/* 响应式：视口 < 768px 时导航栏转为底部横向 tabbar */
@media (max-width: 767px) {
  .sidebar {
    display: none;
  }

  .tabbar {
    display: flex;
    position: fixed;
    bottom: 0;
    left: 0;
    right: 0;
    height: 60px;
    background-color: var(--color-bg-card);
    border-top: 1px solid var(--color-border);
    z-index: 100;
    box-shadow: 0 -2px 8px rgba(0,0,0,0.04);
    padding-bottom: env(safe-area-inset-bottom);
  }

  .tabbar-item {
    flex: 1;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: 3px;
    color: var(--color-text-secondary);
    font-size: 11px;
    transition: all 0.2s ease;
    position: relative;
  }

  .tabbar-item.router-link-active {
    color: var(--color-primary);
    font-weight: 600;
  }

  .tabbar-item.router-link-active::before {
    content: '';
    position: absolute;
    top: 0;
    left: 50%;
    transform: translateX(-50%);
    width: 24px;
    height: 2px;
    background-color: var(--color-primary);
    border-radius: 0 0 2px 2px;
  }

  .tabbar-icon {
    width: 20px;
    height: 20px;
    font-size: 20px;
    transition: transform 0.2s ease;
    flex-shrink: 0;
  }

  .tabbar-icon svg {
    width: 100%;
    height: 100%;
  }

  .tabbar-item.router-link-active .tabbar-icon {
    transform: scale(1.05);
  }

  .tabbar-label {
    line-height: 1;
  }

  /* 主内容区底部留出 tabbar 高度的 padding */
  .content {
    padding: var(--spacing-md);
    padding-bottom: 72px;
  }

  .topbar {
    padding: 0 var(--spacing-md);
  }
}
</style>
