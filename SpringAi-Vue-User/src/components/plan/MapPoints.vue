<script setup>
import MiniMap from './MiniMap.vue'

const props = defineProps({
  // 地图点位数组，每项：{ date, attractions: [{ theme, name, address, intro }] }
  points: { type: Array, default: () => [] },
})

// 组合景点标题：标题•景点名称（如"老厦门记忆•沙坡尾"），缺字段时回退展示非空部分
function attractionTitle(attr) {
  const theme = (attr.theme || '').trim()
  const name = (attr.name || '').trim()
  if (theme && name) return `${theme}•${name}`
  return theme || name || '景点'
}
</script>

<template>
  <el-card class="map-points" shadow="never">
    <template #header>
      <div class="card-header">
        <el-icon class="header-icon"><Location /></el-icon>
        <span class="header-title">地图点位明细</span>
      </div>
    </template>

    <div v-if="points.length">
      <div
        v-for="(group, index) in points"
        :key="group.date"
        class="date-group"
        :class="{ 'first-group': index === 0 }"
      >
        <!-- 日期分组标题 -->
        <div class="date-title">
          <el-icon class="date-icon"><Calendar /></el-icon>
          <span>{{ group.date }}</span>
        </div>

        <!-- 景点列表 -->
        <el-row :gutter="16">
          <el-col
            v-for="(attr, i) in group.attractions || []"
            :key="i"
            :span="8"
            :xs="24"
            class="attraction-col"
          >
            <div class="attraction-card">
              <div class="attraction-theme">{{ attractionTitle(attr) }}</div>
              <div class="attraction-address">
                <el-icon class="address-icon"><Position /></el-icon>
                <span>{{ attr.address }}</span>
              </div>
              <div class="attraction-intro">{{ attr.intro }}</div>
              <!--
                每个景点下方嵌入一个可拖动的小地图。
                优先使用后端回填的 lat/lng 直接初始化；缺失时 MiniMap 内部回退到 AMap Geocoder 解析。
                高度 160px，仅展示当前景点的位置，禁用滚轮缩放避免与页面滚动冲突。
                已内置 IntersectionObserver 懒加载：进入视口才创建地图实例，离开视口销毁。
              -->
              <MiniMap
                :address="attr.address"
                :title="attractionTitle(attr)"
                :lng="attr.lng"
                :lat="attr.lat"
                :zoom="14"
              />
            </div>
          </el-col>
        </el-row>
      </div>
    </div>

    <!-- 空数据兜底 -->
    <el-empty v-else description="暂无点位数据" />
  </el-card>
</template>

<style scoped>
.map-points {
  border-radius: var(--radius-lg);
  border: 1px solid var(--color-border);
}

/* 卡片标题 */
.card-header {
  display: flex;
  align-items: center;
  gap: var(--spacing-sm);
}

.header-icon {
  font-size: 18px;
  color: var(--color-primary);
}

.header-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--color-text-primary);
}

/* 日期分组 */
.date-group {
  margin: var(--spacing-lg) 0 var(--spacing-sm);
}

.date-group.first-group {
  margin-top: 0;
}

.date-title {
  display: flex;
  align-items: center;
  gap: var(--spacing-xs);
  font-size: 16px;
  font-weight: 700;
  color: var(--color-text-primary);
  margin-bottom: var(--spacing-md);
}

.date-icon {
  font-size: 16px;
  color: var(--color-primary);
}

/* 景点列：纵向间距 */
.attraction-col {
  margin-bottom: var(--spacing-md);
}

/* 景点卡片 */
.attraction-card {
  background-color: #fafafa;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  padding: var(--spacing-md);
  transition: box-shadow 0.2s ease;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
}

.attraction-card:hover {
  box-shadow: var(--shadow-sm);
}

/* 景点主题 */
.attraction-theme {
  font-size: 15px;
  font-weight: 600;
  color: var(--color-primary);
  margin-bottom: var(--spacing-xs);
  word-break: break-word;
}

/* 景点地址 */
.attraction-address {
  display: flex;
  align-items: flex-start;
  gap: var(--spacing-xs);
  font-size: 13px;
  color: var(--color-text-secondary);
  line-height: 1.5;
  word-break: break-word;
}

.address-icon {
  flex-shrink: 0;
  font-size: 13px;
  margin-top: 2px;
}

/* 景点简介 */
.attraction-intro {
  margin-top: var(--spacing-xs);
  font-size: 14px;
  line-height: 1.6;
  color: var(--color-text-regular);
  word-break: break-word;
}
</style>
