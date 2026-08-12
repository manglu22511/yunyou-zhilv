<script setup>
import { ref, onMounted, onBeforeUnmount } from 'vue'

defineProps({
  tripTitle: String, // 行程标题，如"厦门旅行计划"
  planId: String, // 行程ID（用户账号名称）
  dateRange: String, // 日期范围，如"2026-07-10 ~ 2026-07-14"
  locations: Array, // 旅行地点数组，如['厦门', '鼓浪屿']
  travelTips: String, // 旅行提示文本
})

// 响应式：根据视口宽度切换 el-descriptions 列数
const descColumn = ref(2)
const handleResize = () => {
  descColumn.value = window.innerWidth < 768 ? 1 : 2
}
onMounted(() => {
  handleResize()
  window.addEventListener('resize', handleResize)
})
onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
})
</script>

<template>
  <el-card class="trip-overview-card" shadow="never">
    <template #header>
      <div class="card-header">
        <el-icon class="card-icon"><Calendar /></el-icon>
        <span class="card-title">行程概览</span>
      </div>
    </template>

    <el-descriptions :column="descColumn" border>
      <el-descriptions-item label="行程标题">
        {{ tripTitle }}
      </el-descriptions-item>
      <el-descriptions-item label="行程ID">
        {{ planId }}
      </el-descriptions-item>
      <el-descriptions-item label="日期范围">
        {{ dateRange }}
      </el-descriptions-item>
      <el-descriptions-item label="旅行地点">
        <span class="location-tags">
          <el-tag
            v-for="loc in locations"
            :key="loc"
            type="primary"
            plain
            class="location-tag"
          >
            {{ loc }}
          </el-tag>
          <span v-if="!locations || !locations.length" class="empty-text">
            暂无地点
          </span>
        </span>
      </el-descriptions-item>
      <el-descriptions-item label="旅行提示" :span="descColumn">
        {{ travelTips || '暂无旅行提示' }}
      </el-descriptions-item>
    </el-descriptions>
  </el-card>
</template>

<style scoped>
.trip-overview-card {
  border-radius: var(--radius-lg);
  border: 1px solid var(--color-border);
}

.card-header {
  display: flex;
  align-items: center;
  gap: var(--spacing-sm);
}

.card-icon {
  font-size: 18px;
  color: var(--color-primary);
}

.card-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--color-text-primary);
}

/* 地点标签组 */
.location-tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px;
}

.location-tag {
  margin-right: 4px;
}

.empty-text {
  color: var(--color-text-secondary);
  font-size: 13px;
}

/* 旅行提示整行展示 */
.trip-overview-card :deep(.el-descriptions__label) {
  width: 100px;
  color: var(--color-text-secondary);
  background-color: var(--color-bg-page);
}

.trip-overview-card :deep(.el-descriptions__content) {
  color: var(--color-text-primary);
}

/* 移动端响应式 */
@media (max-width: 767px) {
  .trip-overview-card :deep(.el-descriptions__label) {
    width: 80px;
  }
}
</style>
