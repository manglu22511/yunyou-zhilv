<script setup>
defineProps({
  itinerary: {
    type: Array,
    default: () => [],
  },
})
</script>

<template>
  <div class="daily-itinerary">
    <!-- 空数据兜底 -->
    <el-empty
      v-if="!itinerary || itinerary.length === 0"
      description="暂无行程安排"
    />

    <!-- 每日行程时间线 -->
    <el-timeline v-else class="itinerary-timeline">
      <el-timeline-item
        v-for="item in itinerary"
        :key="item.day"
        :timestamp="item.date ? `第${item.day}天 · ${item.date}` : `第${item.day}天`"
        placement="top"
        hollow
      >
        <el-card class="day-card" shadow="hover">
          <!-- 当天标题 -->
          <div class="day-title">第{{ item.day }}天：{{ item.title }}</div>

          <!-- 主要景点 -->
          <div class="section">
            <div class="section-title">
              <el-icon><LocationInformation /></el-icon>
              <span>主要景点</span>
            </div>
            <div class="section-content">
              <template v-if="item.attractions && item.attractions.length">
                <div
                  v-for="(attr, idx) in item.attractions"
                  :key="idx"
                  class="attraction-item"
                >
                  <div class="attraction-name">{{ attr.name }}</div>
                  <div v-if="attr.address" class="attraction-address">{{ attr.address }}</div>
                </div>
              </template>
              <span v-else class="empty-text">暂无景点安排</span>
            </div>
          </div>

          <!-- 餐饮建议 -->
          <div v-if="item.food || (item.restaurants && item.restaurants.length)" class="section">
            <div class="section-title">
              <el-icon><Food /></el-icon>
              <span>餐饮建议</span>
            </div>
            <div class="section-content">
              <!-- 结构化餐馆列表（含详细地址与人均消费） -->
              <div
                v-if="item.restaurants && item.restaurants.length"
                class="restaurant-list"
              >
                <div
                  v-for="(r, ridx) in item.restaurants"
                  :key="ridx"
                  class="restaurant-item"
                >
                  <div class="restaurant-name">
                    {{ r.name }}
                    <el-tag v-if="r.avgPrice" size="small" type="warning">
                      人均 {{ r.avgPrice }}
                    </el-tag>
                  </div>
                  <div v-if="r.address" class="restaurant-address">📍 {{ r.address }}</div>
                  <div v-if="r.recommend" class="restaurant-recommend">
                    推荐：{{ r.recommend }}
                  </div>
                </div>
              </div>
              <!-- 旧版字符串兜底 -->
              <template v-else>{{ item.food }}</template>
            </div>
          </div>

          <!-- 住宿安排 -->
          <div v-if="item.accommodation" class="section">
            <div class="section-title">
              <el-icon><House /></el-icon>
              <span>住宿安排</span>
            </div>
            <div class="section-content">{{ item.accommodation }}</div>
          </div>

          <!-- 交通信息 -->
          <div
            v-if="item.transport || (item.transportSegments && item.transportSegments.length)"
            class="section"
          >
            <div class="section-title">
              <el-icon><Van /></el-icon>
              <span>交通信息</span>
            </div>
            <div class="section-content">
              <!-- 结构化交通表格 -->
              <el-table
                v-if="item.transportSegments && item.transportSegments.length"
                :data="item.transportSegments"
                size="small"
                border
                class="transport-table"
              >
                <el-table-column prop="origin" label="出发地" min-width="130" show-overflow-tooltip />
                <el-table-column prop="destination" label="目的地" min-width="130" show-overflow-tooltip />
                <el-table-column label="交通方式" width="100">
                  <template #default="{ row }">
                    <el-tag
                      size="small"
                      :type="row.mode === '步行' ? 'success' : 'primary'"
                    >
                      {{ row.mode || '—' }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="details" label="路线详情" min-width="260" show-overflow-tooltip />
                <el-table-column label="预计耗时" width="110">
                  <template #default="{ row }">{{ row.duration || '—' }}</template>
                </el-table-column>
                <el-table-column label="费用" width="90">
                  <template #default="{ row }">{{ row.cost || '—' }}</template>
                </el-table-column>
                <el-table-column prop="notice" label="注意事项" min-width="210" show-overflow-tooltip />
              </el-table>
              <!-- 旧版字符串兜底 -->
              <template v-else>{{ item.transport }}</template>
            </div>
          </div>

          <!-- 旅行建议 -->
          <div v-if="item.tips" class="section">
            <div class="section-title">
              <el-icon><InfoFilled /></el-icon>
              <span>旅行建议</span>
            </div>
            <div class="section-content">
              <el-alert
                :title="item.tips"
                type="info"
                :closable="false"
                show-icon
              />
            </div>
          </div>
        </el-card>
      </el-timeline-item>
    </el-timeline>
  </div>
</template>

<style scoped>
.daily-itinerary {
  width: 100%;
}

/* 时间线：轴线与节点使用主色 */
.itinerary-timeline :deep(.el-timeline__line) {
  background-color: var(--color-primary);
}

.itinerary-timeline :deep(.el-timeline__node) {
  background-color: var(--color-primary);
  border-color: var(--color-primary);
}

/* 时间戳字号与颜色 */
.itinerary-timeline :deep(.el-timeline-item__timestamp) {
  font-size: 14px;
  font-weight: 600;
  color: var(--color-text-primary);
}

/* 每日卡片 */
.day-card {
  margin-bottom: var(--spacing-md);
  border-radius: var(--radius-lg);
  border: 1px solid var(--color-border);
  transition: box-shadow 0.3s ease, transform 0.3s ease;
}

.day-card:hover {
  box-shadow: var(--shadow-md);
  transform: translateY(-2px);
}

/* 当天标题 */
.day-title {
  font-size: 18px;
  font-weight: 600;
  color: var(--color-primary);
  line-height: 1.4;
}

/* 分区块 */
.section {
  margin-top: var(--spacing-lg);
}

.section + .section {
  padding-top: var(--spacing-md);
  border-top: 1px solid var(--color-border);
}

.section-title {
  display: flex;
  align-items: center;
  gap: var(--spacing-xs);
  font-size: 14px;
  font-weight: 600;
  color: var(--color-text-primary);
}

.section-title .el-icon {
  font-size: 16px;
  color: var(--color-primary);
}

.section-content {
  padding-left: 24px;
  margin-top: var(--spacing-sm);
  font-size: 14px;
  line-height: 1.8;
  color: var(--color-text-regular);
}

/* 餐馆列表 */
.restaurant-list {
  display: flex;
  flex-direction: column;
  gap: var(--spacing-sm);
}

.restaurant-item {
  padding: var(--spacing-sm) var(--spacing-md);
  background: var(--color-bg-secondary, #f7f8fa);
  border-radius: var(--radius-md);
}

.restaurant-name {
  display: flex;
  align-items: center;
  gap: var(--spacing-xs);
  font-size: 15px;
  font-weight: 600;
  color: var(--color-text-primary);
}

.restaurant-address {
  margin-top: 4px;
  font-size: 13px;
  color: var(--color-text-secondary);
}

.restaurant-recommend {
  margin-top: 4px;
  font-size: 13px;
  color: var(--color-primary);
}

/* 交通表格 */
.transport-table {
  width: 100%;
  border-radius: var(--radius-sm);
  overflow: hidden;
}

.transport-table :deep(.el-table__cell) {
  font-size: 13px;
}

/* 景点项 */
.attraction-item {
  margin-bottom: var(--spacing-sm);
}

.attraction-item:last-child {
  margin-bottom: 0;
}

.attraction-name {
  font-size: 15px;
  font-weight: 600;
  color: var(--color-text-primary);
}

.attraction-address {
  margin-top: 4px;
  font-size: 13px;
  color: var(--color-text-secondary);
}

/* 空提示文本 */
.empty-text {
  color: var(--color-text-secondary);
}

/* 响应式：< 768px 卡片内边距收窄 */
@media (max-width: 767px) {
  .day-card :deep(.el-card__body) {
    padding: var(--spacing-sm) var(--spacing-md);
  }

  .section-content {
    padding-left: var(--spacing-md);
    line-height: 1.7;
  }
}
</style>
