<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { usePlanResultStore } from '../stores/planResult'

const router = useRouter()
const planResultStore = usePlanResultStore()

// 表单引用
const formRef = ref(null)

// 提交中状态
const loading = ref(false)

// 常见城市列表（本地静态数据）
const cityList = [
  '北京', '上海', '广州', '深圳', '成都', '杭州', '重庆', '西安',
  '南京', '武汉', '苏州', '厦门', '青岛', '昆明', '大理', '丽江',
  '三亚', '拉萨', '桂林', '张家界',
]

// 节奏 / 住宿 / 偏好 选项
const paceOptions = [
  { label: '轻松', value: '轻松' },
  { label: '适中', value: '适中' },
  { label: '紧凑', value: '紧凑' },
]

const accommodationOptions = [
  { label: '舒适型', value: '舒适型' },
  { label: '高档型', value: '高档型' },
  { label: '经济型', value: '经济型' },
]

const travelPreferenceOptions = [
  { label: '自然风景', value: '自然风景' },
  { label: '拍照', value: '拍照' },
  { label: '美食', value: '美食' },
  { label: '古镇', value: '古镇' },
  { label: '休闲', value: '休闲' },
  { label: '小资', value: '小资' },
]

const foodPreferenceOptions = [
  { label: '少辣', value: '少辣' },
  { label: '重辣', value: '重辣' },
  { label: '清淡', value: '清淡' },
]

// 表单数据
const form = reactive({
  city: '',
  startDate: '',
  endDate: '',
  travelers: 1,
  pace: '',
  accommodation: '',
  budget: 1000,
  travelPreferences: [],
  foodPreferences: [],
  extraRequirements: '',
})

// 校验规则
const rules = {
  city: [{ required: true, message: '请选择或输入城市名称', trigger: 'change' }],
  startDate: [{ required: true, message: '请选择开始日期', trigger: 'change' }],
  endDate: [
    { required: true, message: '请选择结束日期', trigger: 'change' },
    {
      validator: (rule, value, callback) => {
        if (value && form.startDate && value <= form.startDate) {
          callback(new Error('结束日期须晚于开始日期'))
        } else {
          callback()
        }
      },
      trigger: 'change',
    },
  ],
  travelers: [
    { required: true, message: '请填写旅行人数', trigger: 'change' },
    { type: 'number', min: 1, max: 10, message: '旅行人数须为 1-10', trigger: 'change' },
  ],
  pace: [{ required: true, message: '请选择节奏偏好', trigger: 'change' }],
  accommodation: [{ required: true, message: '请选择住宿偏好', trigger: 'change' }],
  budget: [
    { required: true, message: '请填写旅行预算', trigger: 'change' },
    { type: 'number', min: 1, message: '预算必须大于 0', trigger: 'change' },
  ],
}

// 城市联想：按输入过滤
const querySearchCity = (queryString, cb) => {
  const results = queryString
    ? cityList.filter((city) => city.toLowerCase().includes(queryString.toLowerCase()))
    : cityList
  cb(results.map((value) => ({ value })))
}

// 开始日期：禁用今天之前
const disableStartDate = (date) => {
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  return date.getTime() < today.getTime()
}

// 结束日期：禁用开始日期及之前（须晚于开始日期）
const disableEndDate = (date) => {
  if (!form.startDate) {
    // 未选开始日期时，同样禁用今天之前
    const today = new Date()
    today.setHours(0, 0, 0, 0)
    return date.getTime() < today.getTime()
  }
  const start = new Date(form.startDate)
  start.setHours(0, 0, 0, 0)
  return date.getTime() <= start.getTime()
}

// 标签选择切换（用于多选偏好）
const togglePreference = (field, value) => {
  const arr = form[field]
  const idx = arr.indexOf(value)
  if (idx === -1) {
    arr.push(value)
  } else {
    arr.splice(idx, 1)
  }
}

// 生成行程：校验通过后将参数存入 store，跳转至规划结果页面等待后端返回
const handleSubmit = async () => {
  if (!formRef.value) return
  try {
    await formRef.value.validate()
  } catch {
    // 校验未通过：el-form 自动在字段下方显示错误
    return
  }

  loading.value = true
  const payload = {
    city: form.city,
    startDate: form.startDate,
    endDate: form.endDate,
    travelers: form.travelers,
    pace: form.pace,
    accommodation: form.accommodation,
    budget: form.budget,
    travelPreferences: form.travelPreferences,
    foodPreferences: form.foodPreferences,
    extraRequirements: form.extraRequirements,
  }
  // 将参数存入 store，由结果页面发起生成请求
  planResultStore.setPendingPayload(payload)
  loading.value = false
  router.push('/checklist')
}
</script>

<template>
  <div class="plan-page">
    <el-form
      ref="formRef"
      :model="form"
      :rules="rules"
      label-position="top"
      size="large"
    >
      <!-- 基础信息区 -->
      <el-card class="plan-card" shadow="never">
        <template #header>
          <h2 class="card-title">基础信息</h2>
        </template>

        <el-row :gutter="20">
          <el-col :xs="24" :sm="12">
            <el-form-item label="城市名称" prop="city">
              <el-autocomplete
                v-model="form.city"
                :fetch-suggestions="querySearchCity"
                placeholder="请输入或选择城市"
                value-key="value"
                clearable
                class="full-width"
              >
                <template #prefix>
                  <el-icon><Location /></el-icon>
                </template>
              </el-autocomplete>
            </el-form-item>
          </el-col>

          <el-col :xs="24" :sm="12">
            <el-form-item label="旅行人数" prop="travelers">
              <el-input-number
                v-model="form.travelers"
                :min="1"
                :max="10"
                class="full-width"
              />
            </el-form-item>
          </el-col>

          <el-col :xs="24" :sm="12">
            <el-form-item label="开始日期" prop="startDate">
              <el-date-picker
                v-model="form.startDate"
                type="date"
                placeholder="请选择开始日期"
                value-format="YYYY-MM-DD"
                :disabled-date="disableStartDate"
                class="full-width"
              />
            </el-form-item>
          </el-col>

          <el-col :xs="24" :sm="12">
            <el-form-item label="结束日期" prop="endDate">
              <el-date-picker
                v-model="form.endDate"
                type="date"
                placeholder="请选择结束日期"
                value-format="YYYY-MM-DD"
                :disabled-date="disableEndDate"
                class="full-width"
              />
            </el-form-item>
          </el-col>
        </el-row>
      </el-card>

      <!-- 偏好设置区 -->
      <el-card class="plan-card" shadow="never">
        <template #header>
          <h2 class="card-title">偏好设置</h2>
        </template>

        <el-row :gutter="20">
          <el-col :xs="24" :sm="12">
            <el-form-item label="节奏偏好" prop="pace">
              <el-radio-group v-model="form.pace" class="preference-group">
                <el-radio-button
                  v-for="item in paceOptions"
                  :key="item.value"
                  :value="item.value"
                >
                  {{ item.label }}
                </el-radio-button>
              </el-radio-group>
            </el-form-item>
          </el-col>

          <el-col :xs="24" :sm="12">
            <el-form-item label="住宿偏好" prop="accommodation">
              <el-radio-group v-model="form.accommodation" class="preference-group">
                <el-radio-button
                  v-for="item in accommodationOptions"
                  :key="item.value"
                  :value="item.value"
                >
                  {{ item.label }}
                </el-radio-button>
              </el-radio-group>
            </el-form-item>
          </el-col>

          <el-col :xs="24" :sm="12">
            <el-form-item label="旅行预算" prop="budget">
              <div class="budget-wrapper full-width">
                <span class="budget-prefix">¥</span>
                <el-input-number
                  v-model="form.budget"
                  :min="1"
                  :step="100"
                  controls-position="right"
                  class="budget-input"
                />
                <span class="budget-suffix">元</span>
              </div>
            </el-form-item>
          </el-col>

          <el-col :xs="24" :sm="12">
            <el-form-item label="旅行偏好">
              <div class="tag-select-group">
                <div
                  v-for="item in travelPreferenceOptions"
                  :key="item.value"
                  :class="['tag-item', { active: form.travelPreferences.includes(item.value) }]"
                  @click="togglePreference('travelPreferences', item.value)"
                >
                  {{ item.label }}
                </div>
              </div>
            </el-form-item>
          </el-col>

          <el-col :xs="24" :sm="12">
            <el-form-item label="饮食偏好">
              <div class="tag-select-group">
                <div
                  v-for="item in foodPreferenceOptions"
                  :key="item.value"
                  :class="['tag-item', { active: form.foodPreferences.includes(item.value) }]"
                  @click="togglePreference('foodPreferences', item.value)"
                >
                  {{ item.label }}
                </div>
              </div>
            </el-form-item>
          </el-col>

          <el-col :xs="24" :sm="24">
            <el-form-item label="额外要求">
              <el-input
                v-model="form.extraRequirements"
                type="textarea"
                :rows="4"
                :maxlength="500"
                show-word-limit
                placeholder="如有其他需求或说明，请在此填写"
              />
            </el-form-item>
          </el-col>
        </el-row>
      </el-card>

      <!-- 生成行程按钮 -->
      <div class="submit-bar">
        <el-button
          type="primary"
          size="large"
          :loading="loading"
          class="submit-button"
          @click="handleSubmit"
        >
          生成行程
        </el-button>
      </div>
    </el-form>
  </div>
</template>

<style scoped>
.plan-page {
  width: 100%;
}

/* 卡片：纵向排列、间距 */
.plan-card {
  margin-bottom: var(--spacing-lg);
  border-radius: var(--radius-lg);
  border: 1px solid var(--color-border);
  box-shadow: var(--shadow-sm);
}

/* 卡片标题 */
.card-title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: var(--color-text-primary);
}

/* 表单项宽度撑满 */
.full-width {
  width: 100%;
}

/* 预算输入：¥ 前缀 + 元 后缀 */
.budget-wrapper {
  display: flex;
  align-items: center;
  gap: var(--spacing-sm);
}

.budget-prefix {
  font-size: 16px;
  font-weight: 600;
  color: var(--color-text-regular);
  line-height: 1;
}

.budget-input {
  flex: 1;
}

.budget-suffix {
  font-size: 14px;
  color: var(--color-text-secondary);
  line-height: 1;
}

/* 提交按钮区 */
.submit-bar {
  display: flex;
  justify-content: center;
  margin-top: var(--spacing-lg);
}

.submit-button {
  width: 200px;
}

/* 单选按钮组样式 */
.preference-group {
  display: flex;
  gap: var(--spacing-sm);
}

.preference-group :deep(.el-radio-button) {
  flex: 1;
}

.preference-group :deep(.el-radio-button__inner) {
  width: 100%;
  border-radius: var(--radius-md);
  border: 1px solid var(--color-border);
  padding: 10px 16px;
  font-weight: 500;
  transition: all 0.2s ease;
}

.preference-group :deep(.el-radio-button:first-child .el-radio-button__inner) {
  border-radius: var(--radius-md);
}

.preference-group :deep(.el-radio-button:last-child .el-radio-button__inner) {
  border-radius: var(--radius-md);
}

.preference-group :deep(.el-radio-button__original-radio:checked + .el-radio-button__inner) {
  border-color: var(--color-primary);
  background-color: var(--color-primary);
  color: #fff;
  box-shadow: none;
}

.preference-group :deep(.el-radio-button__inner:hover) {
  border-color: var(--color-primary);
  color: var(--color-primary);
}

/* 标签选择器样式 */
.tag-select-group {
  display: flex;
  flex-wrap: wrap;
  gap: var(--spacing-sm);
}

.tag-item {
  padding: 8px 16px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  font-size: 14px;
  color: var(--color-text-regular);
  background: var(--color-bg-card);
  cursor: pointer;
  transition: all 0.2s ease;
  user-select: none;
}

.tag-item:hover {
  border-color: var(--color-primary);
  color: var(--color-primary);
}

.tag-item.active {
  border-color: var(--color-primary);
  background-color: var(--color-primary);
  color: #fff;
}

/* 移动端响应式：< 768px 字段单列 */
@media (max-width: 767px) {
  .plan-page {
    max-width: 100%;
  }
}
</style>
