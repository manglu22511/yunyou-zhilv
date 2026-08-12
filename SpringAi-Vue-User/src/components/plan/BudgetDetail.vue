<script setup>
import { computed } from 'vue'

const props = defineProps({
  tickets: Number, // 门票总金额
  hotel: Number, // 住宿总金额
  food: Number, // 餐饮总金额
  transport: Number, // 交通总金额
})

// 金额格式化：千分位 + ¥ 前缀
const formatMoney = (n) => `¥${Number(n || 0).toLocaleString()}`

// 总费用
const total = computed(() =>
  Number(props.tickets || 0) +
  Number(props.hotel || 0) +
  Number(props.food || 0) +
  Number(props.transport || 0),
)

// 费用项配置
const items = computed(() => [
  { label: '门票', value: props.tickets, icon: 'Ticket' },
  { label: '住宿', value: props.hotel, icon: 'House' },
  { label: '餐饮', value: props.food, icon: 'Food' },
  { label: '交通', value: props.transport, icon: 'Van' },
])
</script>

<template>
  <el-card class="budget-detail-card" shadow="never">
    <template #header>
      <div class="card-header">
        <el-icon class="card-icon"><Wallet /></el-icon>
        <span class="card-title">预算明细</span>
      </div>
    </template>

    <el-row :gutter="20" class="budget-grid">
      <el-col
        v-for="item in items"
        :key="item.label"
        :span="6"
        :xs="12"
      >
        <div class="budget-item">
          <el-icon class="budget-icon">
            <component :is="item.icon" />
          </el-icon>
          <div class="budget-label">{{ item.label }}</div>
          <div class="budget-value">{{ formatMoney(item.value) }}</div>
        </div>
      </el-col>
    </el-row>

    <div class="total-row">
      <span class="total-label">总费用：</span>
      <span class="total-value">{{ formatMoney(total) }}</span>
    </div>
  </el-card>
</template>

<style scoped>
.budget-detail-card {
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

/* 费用项网格 */
.budget-grid {
  margin: 0 !important;
}

.budget-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--spacing-xs);
  background: #f7f8fa;
  border-radius: var(--radius-md);
  padding: var(--spacing-md);
  text-align: center;
  transition: transform 0.2s ease, box-shadow 0.2s ease;
}

.budget-item:hover {
  transform: translateY(-2px);
  box-shadow: var(--shadow-sm);
}

.budget-icon {
  font-size: 24px;
  color: var(--color-primary);
}

.budget-label {
  font-size: 13px;
  color: var(--color-text-secondary);
}

.budget-value {
  font-size: 20px;
  font-weight: 600;
  color: var(--color-primary);
}

/* 总费用行 */
.total-row {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: var(--spacing-xs);
  margin-top: var(--spacing-md);
  padding: var(--spacing-md);
  background: rgba(79, 140, 255, 0.08);
  border-radius: var(--radius-md);
}

.total-label {
  font-size: 15px;
  color: var(--color-text-regular);
}

.total-value {
  font-size: 24px;
  font-weight: 700;
  color: var(--color-primary);
}

/* 移动端响应式 */
@media (max-width: 767px) {
  .budget-item {
    margin-bottom: var(--spacing-md);
  }
}
</style>
