<script setup>
import { ref, computed, onMounted, onBeforeUnmount, watch } from 'vue'
import { useRoute } from 'vue-router'
import { Download } from '@element-plus/icons-vue'
import { usePlanResultStore } from '../stores/planResult'
import TripOverview from '../components/plan/TripOverview.vue'
import BudgetDetail from '../components/plan/BudgetDetail.vue'
import DailyExpenses from '../components/plan/DailyExpenses.vue'
import MapPoints from '../components/plan/MapPoints.vue'
import AllAttractionsMap from '../components/plan/AllAttractionsMap.vue'
import DailyItinerary from '../components/plan/DailyItinerary.vue'
import ExportPlanDialog from '../components/plan/ExportPlanDialog.vue'

const route = useRoute()
const planResultStore = usePlanResultStore()

// 页面状态
const loading = ref(false)
const error = ref(false)
const isMockData = ref(false)
// 懒加载显隐控制
const showDailyExpenses = ref(false)
const showMapPoints = ref(false)
const showAllMap = ref(false)
const showItinerary = ref(false)

// ========== AI 思考状态文案轮播 ==========
const thinkingSteps = [
  '正在分析您的旅行偏好...',
  '正在为您匹配目的地景点...',
  '正在规划每日行程路线...',
  '正在生成预算明细...',
  '正在整理旅行小贴士...',
]
const thinkingIndex = ref(0)
let thinkingTimer = null

function startThinkingAnimation() {
  // 重置索引并启动定时器
  thinkingIndex.value = 0
  if (thinkingTimer) clearInterval(thinkingTimer)
  thinkingTimer = setInterval(() => {
    thinkingIndex.value = (thinkingIndex.value + 1) % thinkingSteps.length
  }, 2200)
}

function stopThinkingAnimation() {
  if (thinkingTimer) {
    clearInterval(thinkingTimer)
    thinkingTimer = null
  }
}

onBeforeUnmount(() => {
  stopThinkingAnimation()
})

// 加载规划结果
async function loadPlanResult() {
  loading.value = true
  error.value = false
  isMockData.value = false
  startThinkingAnimation()
  try {
    if (planResultStore.pendingPayload) {
      await planResultStore.generatePlanResult(planResultStore.pendingPayload)
    } else {
      const planId = route.query.planId
      await planResultStore.fetchPlanResult(planId)
    }
  } catch (e) {
    error.value = true
  } finally {
    loading.value = false
    stopThinkingAnimation()
  }
}

// 加载模拟示例数据
function loadMockData() {
  planResultStore.loadMockData()
  isMockData.value = true
  loading.value = false
  error.value = false
  showDailyExpenses.value = false
  showMapPoints.value = false
  showAllMap.value = false
  showItinerary.value = false
}

// 重试
async function retry() {
  planResultStore.clearCache()
  showDailyExpenses.value = false
  showMapPoints.value = false
  showAllMap.value = false
  showItinerary.value = false
  await loadPlanResult()
}

onMounted(() => {
  if (planResultStore.pendingPayload || route.query.planId) {
    loadPlanResult()
  }
})

// 监听路由参数变化，确保从用户中心跳转时能正确加载新数据
watch(
  () => route.query.planId,
  (newPlanId, oldPlanId) => {
    if (newPlanId && newPlanId !== oldPlanId) {
      planResultStore.clearCache()
      loadPlanResult()
    }
  }
)

// 从 currentResult 提取数据，兼容后端字段命名差异
const tripTitle = computed(() => {
  const r = planResultStore.currentResult || {}
  return r.tripTitle || r.title || r.plan_title || '旅行计划'
})

const planId = computed(() => {
  const r = planResultStore.currentResult || {}
  return r.planId || r.plan_id || r.username || r.account || ''
})

const dateRange = computed(() => {
  const r = planResultStore.currentResult || {}
  if (r.dateRange) return r.dateRange
  if (r.date_range) return r.date_range
  const s = r.startDate || r.start_date
  const e = r.endDate || r.end_date
  if (s && e) return `${s} ~ ${e}`
  return s || e || ''
})

const locations = computed(() => {
  const r = planResultStore.currentResult || {}
  return r.locations || r.destination || r.cities || []
})

const travelTips = computed(() => {
  const r = planResultStore.currentResult || {}
  return r.travelTips || r.tips || r.travel_tips || r.notice || ''
})

const budget = computed(() => {
  const r = planResultStore.currentResult || {}
  return r.budget || r.budgetDetail || {}
})

const tickets = computed(() => {
  const b = budget.value
  return b.tickets ?? b.ticket ?? b.ticketsTotal ?? 0
})

const hotel = computed(() => {
  const b = budget.value
  return b.hotel ?? b.accommodation ?? b.hotelTotal ?? 0
})

const food = computed(() => {
  const b = budget.value
  return b.food ?? b.meals ?? b.foodTotal ?? 0
})

const transport = computed(() => {
  const b = budget.value
  return b.transport ?? b.transportation ?? b.transportTotal ?? 0
})

const dailyExpenses = computed(() => {
  const r = planResultStore.currentResult || {}
  return r.dailyExpenses || r.daily_expenses || r.expenses || []
})

const mapPoints = computed(() => {
  const r = planResultStore.currentResult || {}
  return r.mapPoints || r.map_points || r.points || []
})

/**
 * 将 mapPoints（按天分组的结构）拍扁为单层列表
 * 供 AllAttractionsMap 组件渲染总览大地图使用
 * 每项：{ theme, address, intro, date, lat, lng }
 */
const allAttractions = computed(() => {
  const groups = mapPoints.value
  if (!Array.isArray(groups)) return []
  const list = []
  for (const g of groups) {
    const date = g.date || g.day || ''
    const items = g.attractions || g.points || []
    for (const a of items) {
      list.push({
        theme: a.theme || a.name || a.title || '景点',
        address: a.address || '',
        intro: a.intro || a.description || '',
        date,
        lat: a.lat,
        lng: a.lng,
      })
    }
  }
  return list
})

const dailyItinerary = computed(() => {
  const r = planResultStore.currentResult || {}
  return r.dailyItinerary || r.daily_itinerary || r.itinerary || r.schedule || []
})

const hasData = computed(() => !!planResultStore.currentResult)

// 导出行程单弹窗
const exportVisible = ref(false)
const exportItem = ref(null)

const handleOpenExport = () => {
  const r = planResultStore.currentResult
  if (!r) return
  exportItem.value = {
    planId: r.planId || r.plan_id,
    tripTitle: r.tripTitle || r.title || r.plan_title,
    city: r.locations?.[0] || r.destination || '',
  }
  exportVisible.value = true
}
</script>

<template>
  <div class="plan-result-page">
    <!-- 页面标题栏：渐变背景 + 标题 + 副标题 -->
    <div class="page-header">
      <div class="page-header-content">
        <h1 class="page-title">规划结果</h1>
        <p class="page-subtitle" v-if="hasData && tripTitle">{{ tripTitle }}</p>
        <p class="page-subtitle" v-else>查看您的专属旅行方案</p>
      </div>
      <div class="page-header-actions" v-if="hasData || !loading">
        <el-tag v-if="isMockData" type="warning" size="small" effect="light">示例数据</el-tag>
        <el-button
          v-if="!hasData && !loading"
          type="primary"
          size="small"
          round
          @click="loadMockData"
        >
          查看示例
        </el-button>
        <el-button
          v-if="hasData && Number.isInteger(Number(planResultStore.currentResult.planId))"
          type="primary"
          size="small"
          round
          :icon="Download"
          plain
          @click="handleOpenExport"
        >
          导出
        </el-button>
      </div>
    </div>

    <!-- 加载中：AI 思考动画 -->
    <div v-if="loading" class="ai-thinking">
      <!-- 中心动画区：脉冲环 + 旋转光环 + AI 图标 -->
      <div class="ai-orb">
        <div class="orb-ring orb-ring-1"></div>
        <div class="orb-ring orb-ring-2"></div>
        <div class="orb-ring orb-ring-3"></div>
        <div class="orb-core">
          <span class="orb-icon">AI</span>
        </div>
        <div class="orb-particles">
          <span class="particle particle-1"></span>
          <span class="particle particle-2"></span>
          <span class="particle particle-3"></span>
          <span class="particle particle-4"></span>
        </div>
      </div>

      <!-- 文案区：标题 + 轮播状态文字 -->
      <div class="thinking-text">
        <h3 class="thinking-title">大模型正在为您规划行程</h3>
        <transition name="text-fade" mode="out-in">
          <p class="thinking-step" :key="thinkingIndex">{{ thinkingSteps[thinkingIndex] }}</p>
        </transition>
      </div>

      <!-- 进度点 -->
      <div class="thinking-dots">
        <span
          v-for="(step, idx) in thinkingSteps"
          :key="idx"
          :class="['dot', { active: idx === thinkingIndex, passed: idx < thinkingIndex }]"
        ></span>
      </div>

      <!-- 底部轻量骨架：暗示内容结构 -->
      <div class="thinking-skeleton">
        <div class="skeleton-line skeleton-line-title"></div>
        <div class="skeleton-line"></div>
        <div class="skeleton-line skeleton-line-short"></div>
      </div>
    </div>

    <!-- 加载失败 -->
    <el-result
      v-else-if="error"
      icon="error"
      title="加载失败"
      sub-title="规划结果加载失败，请稍后重试"
    >
      <template #extra>
        <el-button type="primary" @click="retry">重试</el-button>
        <el-button @click="loadMockData">查看示例</el-button>
      </template>
    </el-result>

    <!-- 无数据提示 -->
    <el-empty
      v-else-if="!hasData"
      description="暂无规划结果，请先提交规划或查看示例"
    >
      <template #extra>
        <el-button type="primary" round @click="loadMockData">查看示例</el-button>
      </template>
    </el-empty>

    <!-- 加载成功：渲染所有模块 -->
    <template v-else>
      <!-- 首屏模块：行程概览 + 预算明细 -->
      <el-row :gutter="24" class="overview-row">
        <el-col :span="12" :xs="24" class="overview-col">
          <TripOverview
            :trip-title="tripTitle"
            :plan-id="planId"
            :date-range="dateRange"
            :locations="locations"
            :travel-tips="travelTips"
          />
        </el-col>
        <el-col :span="12" :xs="24" class="overview-col">
          <BudgetDetail
            :tickets="tickets"
            :hotel="hotel"
            :food="food"
            :transport="transport"
          />
        </el-col>
      </el-row>

      <!-- 懒加载模块：按天花费 -->
      <div
        v-lazy-render="(visible) => { if (visible) showDailyExpenses = true }"
        class="lazy-section"
      >
        <transition name="section-fade">
          <DailyExpenses v-if="showDailyExpenses" :expenses="dailyExpenses" />
        </transition>
        <el-skeleton v-if="!showDailyExpenses" :rows="4" animated />
      </div>

      <!-- 懒加载模块：地图点位 -->
      <div
        v-lazy-render="(visible) => { if (visible) showMapPoints = true }"
        class="lazy-section"
      >
        <transition name="section-fade">
          <MapPoints v-if="showMapPoints" :points="mapPoints" />
        </transition>
        <el-skeleton v-if="!showMapPoints" :rows="4" animated />
      </div>

      <!--
        懒加载模块：全部景点地图总览
        位置：地图点位明细卡片正下方（按用户要求）
        数据源：allAttractions（由 mapPoints 拍扁得到）
      -->
      <div
        v-lazy-render="(visible) => { if (visible) showAllMap = true }"
        class="lazy-section"
      >
        <transition name="section-fade">
          <AllAttractionsMap
            v-if="showAllMap && allAttractions.length"
            :attractions="allAttractions"
          />
        </transition>
        <el-skeleton v-if="!showAllMap" :rows="4" animated />
      </div>

      <!-- 懒加载模块：每日行程 -->
      <div
        v-lazy-render="(visible) => { if (visible) showItinerary = true }"
        class="lazy-section"
      >
        <transition name="section-fade">
          <DailyItinerary v-if="showItinerary" :itinerary="dailyItinerary" />
        </transition>
        <el-skeleton v-if="!showItinerary" :rows="4" animated />
      </div>
    </template>

    <!-- 导出行程单弹窗 -->
    <ExportPlanDialog
      v-model:visible="exportVisible"
      :plan-item="exportItem"
    />
  </div>
</template>

<style scoped>
.plan-result-page {
  max-width: 1200px;
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: var(--spacing-xl);
}

/* 页面标题栏：渐变背景卡片 */
.page-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--spacing-md);
  padding: var(--spacing-xl) var(--spacing-xl);
  border-radius: var(--radius-lg);
  background: linear-gradient(135deg, #4f8cff 0%, #6fa3ff 100%);
  box-shadow: 0 4px 20px rgba(79, 140, 255, 0.25);
}

.page-header-content {
  display: flex;
  flex-direction: column;
  gap: var(--spacing-xs);
  min-width: 0;
}

.page-title {
  font-size: 20px;
  font-weight: 700;
  color: #ffffff;
  margin: 0;
  line-height: 1.4;
}

.page-subtitle {
  font-size: 14px;
  color: rgba(255, 255, 255, 0.85);
  margin: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.page-header-actions {
  display: flex;
  align-items: center;
  gap: var(--spacing-sm);
  flex-shrink: 0;
}

/* 首屏模块行 */
.overview-row {
  margin: 0 !important;
}

.overview-col {
  margin-bottom: 0;
}

/* 懒加载模块 */
.lazy-section {
  min-height: 200px;
}

/* 区块淡入过渡动画 */
.section-fade-enter-active {
  transition: opacity 0.4s ease, transform 0.4s ease;
}

.section-fade-enter-from {
  opacity: 0;
  transform: translateY(16px);
}

/* 加载中：AI 思考动画卡片 */
.ai-thinking {
  background: var(--color-bg-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  padding: 56px var(--spacing-xl) 40px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 24px;
  box-shadow: var(--shadow-sm);
  position: relative;
  overflow: hidden;
}

/* 卡片背景：柔和的渐变光晕 */
.ai-thinking::before {
  content: '';
  position: absolute;
  top: -120px;
  left: 50%;
  transform: translateX(-50%);
  width: 360px;
  height: 360px;
  background: radial-gradient(circle, rgba(79, 140, 255, 0.18) 0%, rgba(79, 140, 255, 0) 65%);
  pointer-events: none;
  z-index: 0;
}

.ai-thinking > * {
  position: relative;
  z-index: 1;
}

/* ========== 中心 AI 球体动画 ========== */
.ai-orb {
  position: relative;
  width: 120px;
  height: 120px;
  display: flex;
  align-items: center;
  justify-content: center;
}

/* 三个扩散环 */
.orb-ring {
  position: absolute;
  inset: 0;
  border-radius: 50%;
  border: 2px solid var(--color-primary);
  opacity: 0;
  animation: ring-pulse 2.6s ease-out infinite;
}
.orb-ring-2 { animation-delay: 0.6s; }
.orb-ring-3 { animation-delay: 1.2s; }

@keyframes ring-pulse {
  0% {
    transform: scale(0.4);
    opacity: 0.7;
    border-width: 2px;
  }
  80% {
    opacity: 0.05;
  }
  100% {
    transform: scale(1.4);
    opacity: 0;
    border-width: 1px;
  }
}

/* 中心核心球：渐变 + 缩放呼吸 */
.orb-core {
  position: relative;
  width: 64px;
  height: 64px;
  border-radius: 50%;
  background: linear-gradient(135deg, #4f8cff 0%, #6fa3ff 50%, #9bbcff 100%);
  background-size: 200% 200%;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow:
    0 0 24px rgba(79, 140, 255, 0.45),
    inset 0 0 12px rgba(255, 255, 255, 0.3);
  animation: core-breathe 2.2s ease-in-out infinite,
             core-shine 4s linear infinite;
  z-index: 2;
}

@keyframes core-breathe {
  0%, 100% { transform: scale(1); }
  50% { transform: scale(1.08); }
}

@keyframes core-shine {
  0% { background-position: 0% 50%; }
  100% { background-position: 200% 50%; }
}

.orb-icon {
  color: #fff;
  font-size: 18px;
  font-weight: 700;
  letter-spacing: 1px;
  text-shadow: 0 1px 2px rgba(0, 0, 0, 0.15);
}

/* 围绕核心的小光点：旋转轨道 */
.orb-particles {
  position: absolute;
  inset: 0;
  animation: particles-rotate 4s linear infinite;
}

.particle {
  position: absolute;
  top: 50%;
  left: 50%;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--color-primary);
  box-shadow: 0 0 6px rgba(79, 140, 255, 0.7);
  margin: -3px 0 0 -3px;
}

.particle-1 { animation: particle-orbit 3s linear infinite; }
.particle-2 { animation: particle-orbit 3s linear infinite -1s; }
.particle-3 { animation: particle-orbit 3s linear infinite -2s; }
.particle-4 { animation: particle-orbit 3s linear infinite -1.5s; }

@keyframes particles-rotate {
  /* 容器本身不旋转，只用于建立定位上下文 */
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}

@keyframes particle-orbit {
  from {
    transform: rotate(0deg) translateX(48px) rotate(0deg);
    opacity: 1;
  }
  50% {
    opacity: 0.4;
  }
  to {
    transform: rotate(360deg) translateX(48px) rotate(-360deg);
    opacity: 1;
  }
}

/* ========== 文案区 ========== */
.thinking-text {
  text-align: center;
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-height: 60px;
}

.thinking-title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: var(--color-text-primary);
  letter-spacing: 0.5px;
}

.thinking-step {
  margin: 0;
  font-size: 14px;
  color: var(--color-text-secondary);
  min-height: 22px;
}

/* 文案切换淡入淡出 */
.text-fade-enter-active,
.text-fade-leave-active {
  transition: opacity 0.35s ease, transform 0.35s ease;
}
.text-fade-enter-from {
  opacity: 0;
  transform: translateY(6px);
}
.text-fade-leave-to {
  opacity: 0;
  transform: translateY(-6px);
}

/* ========== 进度点 ========== */
.thinking-dots {
  display: flex;
  gap: 10px;
  align-items: center;
}

.thinking-dots .dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--color-border);
  transition: all 0.4s ease;
}

.thinking-dots .dot.passed {
  background: var(--color-primary-light, #6fa3ff);
  opacity: 0.6;
}

.thinking-dots .dot.active {
  width: 24px;
  border-radius: 4px;
  background: var(--color-primary);
  box-shadow: 0 0 8px rgba(79, 140, 255, 0.5);
}

/* ========== 底部骨架：暗示内容结构 ========== */
.thinking-skeleton {
  width: 100%;
  max-width: 480px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-top: 8px;
}

.skeleton-line {
  height: 10px;
  border-radius: 5px;
  background: linear-gradient(
    90deg,
    var(--color-bg-page) 0%,
    rgba(79, 140, 255, 0.12) 50%,
    var(--color-bg-page) 100%
  );
  background-size: 200% 100%;
  animation: skeleton-shimmer 1.6s ease-in-out infinite;
}

.skeleton-line-title {
  height: 14px;
  width: 40%;
}

.skeleton-line-short {
  width: 60%;
}

@keyframes skeleton-shimmer {
  0% { background-position: 200% 0; }
  100% { background-position: -200% 0; }
}

/* 加载失败结果 */
:deep(.el-result) {
  background: var(--color-bg-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  padding: var(--spacing-xl) var(--spacing-lg);
}

/* 响应式 */
@media (max-width: 767px) {
  .plan-result-page {
    gap: var(--spacing-md);
  }

  .page-header {
    flex-direction: column;
    align-items: flex-start;
    padding: var(--spacing-lg);
  }

  .page-title {
    font-size: 22px;
  }

  .overview-col {
    margin-bottom: var(--spacing-md);
  }

  .ai-thinking {
    padding: 40px var(--spacing-md) 32px;
    gap: 20px;
  }

  .ai-orb {
    /* 整体缩小，粒子轨道半径自动按比例收缩 */
    transform: scale(0.85);
  }

  .thinking-title {
    font-size: 16px;
  }
}
</style>
