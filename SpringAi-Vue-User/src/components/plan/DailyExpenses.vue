<script setup>
import { computed } from 'vue'

const props = defineProps({
  // 每日花费数组，每项：{ date, tickets, food, transport, hotel }
  expenses: { type: Array, default: () => [] },
})

// 金额格式化：¥ + 千分位
const formatMoney = (n) => `¥${Number(n || 0).toLocaleString()}`

// 表格行：每行追加 dayTotal
const rows = computed(() =>
  (props.expenses || []).map((item) => ({
    date: item.date,
    tickets: Number(item.tickets || 0),
    food: Number(item.food || 0),
    transport: Number(item.transport || 0),
    hotel: Number(item.hotel || 0),
    dayTotal:
      Number(item.tickets || 0) +
      Number(item.food || 0) +
      Number(item.transport || 0) +
      Number(item.hotel || 0),
  }))
)

// 总计：所有天数之和
const grandTotal = computed(() =>
  rows.value.reduce((sum, row) => sum + Number(row.dayTotal || 0), 0)
)

// el-table 列格式化器
const moneyFormatter = (row, column, cellValue) => formatMoney(cellValue)

// el-table 合计行
const summaryMethod = ({ columns, data }) => {
  return columns.map((col, index) => {
    if (index === 0) return '总计'
    const key = col.property
    if (!key) return ''
    const total = data.reduce((sum, row) => sum + Number(row[key] || 0), 0)
    return formatMoney(total)
  })
}
</script>

<template>
  <el-card class="daily-expenses" shadow="never">
    <template #header>
      <div class="card-header">
        <el-icon class="header-icon"><TrendCharts /></el-icon>
        <span class="header-title">按天花费</span>
      </div>
    </template>

    <!-- 桌面端表格 -->
    <div v-if="rows.length" class="desktop-table">
      <el-table
        :data="rows"
        show-summary
        :summary-method="summaryMethod"
        border
        stripe
      >
        <el-table-column prop="date" label="日期" min-width="120" />
        <el-table-column
          prop="tickets"
          label="门票"
          align="right"
          :formatter="moneyFormatter"
        />
        <el-table-column
          prop="food"
          label="餐饮"
          align="right"
          :formatter="moneyFormatter"
        />
        <el-table-column
          prop="transport"
          label="交通"
          align="right"
          :formatter="moneyFormatter"
        />
        <el-table-column
          prop="hotel"
          label="住宿"
          align="right"
          :formatter="moneyFormatter"
        />
        <el-table-column
          prop="dayTotal"
          label="合计"
          align="right"
          :formatter="moneyFormatter"
        />
      </el-table>
    </div>

    <!-- 移动端卡片堆叠 -->
    <div v-if="rows.length" class="mobile-cards">
      <div v-for="row in rows" :key="row.date" class="mobile-card">
        <div class="mobile-card-title">{{ row.date }}</div>
        <div class="mobile-row">
          <span class="mobile-label">门票</span>
          <span class="mobile-value">{{ formatMoney(row.tickets) }}</span>
        </div>
        <div class="mobile-row">
          <span class="mobile-label">餐饮</span>
          <span class="mobile-value">{{ formatMoney(row.food) }}</span>
        </div>
        <div class="mobile-row">
          <span class="mobile-label">交通</span>
          <span class="mobile-value">{{ formatMoney(row.transport) }}</span>
        </div>
        <div class="mobile-row">
          <span class="mobile-label">住宿</span>
          <span class="mobile-value">{{ formatMoney(row.hotel) }}</span>
        </div>
        <div class="mobile-row mobile-row-total">
          <span class="mobile-label">合计</span>
          <span class="mobile-value">{{ formatMoney(row.dayTotal) }}</span>
        </div>
      </div>

      <div class="mobile-card mobile-card-grand">
        <div class="mobile-row mobile-row-total">
          <span class="mobile-label">总计</span>
          <span class="mobile-value">{{ formatMoney(grandTotal) }}</span>
        </div>
      </div>
    </div>

    <!-- 空数据兜底 -->
    <el-empty v-if="!rows.length" description="暂无花费数据" />
  </el-card>
</template>

<style scoped>
.daily-expenses {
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

/* 桌面端表格：表头背景 */
.desktop-table :deep(.el-table th.el-table__cell) {
  background-color: #fafafa;
  color: var(--color-text-primary);
  font-weight: 600;
}

/* 合计行高亮加粗 */
.desktop-table :deep(.el-table__footer-wrapper .el-table__cell) {
  color: var(--color-primary);
  font-weight: 700;
}

/* 移动端卡片默认隐藏 */
.mobile-cards {
  display: none;
}

.mobile-card {
  background-color: #f7f8fa;
  border-radius: var(--radius-md);
  padding: var(--spacing-md);
  margin-bottom: var(--spacing-md);
}

.mobile-card-grand {
  background-color: var(--color-bg-card);
  border: 1px solid var(--color-border);
}

.mobile-card-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--color-text-primary);
  margin-bottom: var(--spacing-sm);
}

.mobile-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: var(--spacing-xs) 0;
  font-size: 14px;
  color: var(--color-text-regular);
}

.mobile-label {
  color: var(--color-text-secondary);
}

.mobile-value {
  color: var(--color-text-primary);
}

.mobile-row-total {
  margin-top: var(--spacing-xs);
  padding-top: var(--spacing-sm);
  border-top: 1px dashed var(--color-border);
  font-weight: 700;
}

.mobile-row-total .mobile-label,
.mobile-row-total .mobile-value {
  color: var(--color-primary);
  font-weight: 700;
}

/* 响应式：移动端切换为卡片视图 */
@media (max-width: 767px) {
  .desktop-table {
    display: none;
  }

  .mobile-cards {
    display: block;
  }
}
</style>
