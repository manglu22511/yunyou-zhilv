<script setup>
import { reactive, ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, View, Delete, Download } from '@element-plus/icons-vue'
import { useUserStore } from '../stores/user'
import { getProfile, updateProfile, uploadAvatar } from '../api/user'
import { getPlanHistory, getPlanResult, deletePlan, exportPlan } from '../api/plan'

const router = useRouter()
const userStore = useUserStore()

// 展示用用户信息（来自 store，onMounted 时用接口数据刷新）
const profile = ref({
  username: userStore.userInfo?.username || '',
  email: userStore.userInfo?.email || '',
  nickname: userStore.userInfo?.nickname || '',
  avatar: userStore.userInfo?.avatar || '',
})

// 用户名首字（头像文字兜底）
const avatarText = computed(() => {
  const name = profile.value.nickname?.trim() || profile.value.username?.trim()
  return name ? name.charAt(0).toUpperCase() : '用'
})

const displayName = computed(() => profile.value.nickname?.trim() || profile.value.username?.trim() || '旅行用户')
const displayEmail = computed(() => profile.value.email?.trim() || '未设置邮箱')

// 资料编辑表单
const editFormRef = ref(null)
const editForm = reactive({
  nickname: '',
  email: '',
  avatar: '',
})
const saving = ref(false)
// 头像上传中
const avatarUploading = ref(false)
// 头像预览 URL（已上传返回的 URL）
const avatarPreview = ref('')

// 历史规划列表
const historyList = ref([])
const historyLoading = ref(false)
// 分页
const pageSize = 3
const currentPage = ref(1)

// 当前页数据
const pagedHistory = computed(() => {
  const start = (currentPage.value - 1) * pageSize
  return historyList.value.slice(start, start + pageSize)
})

// 详情弹窗
const detailVisible = ref(false)
const detailItem = ref(null)
const detailLoading = ref(false)
const fullPlanData = ref(null)

// 导出行程单弹窗
const exportVisible = ref(false)
const exportItem = ref(null)
const exportFormat = ref('pdf')
const exporting = ref(false)

// 从 profile 初始化编辑表单
const syncEditFormFromProfile = () => {
  editForm.nickname = profile.value.nickname || ''
  editForm.email = profile.value.email || ''
  editForm.avatar = profile.value.avatar || ''
  avatarPreview.value = profile.value.avatar || ''
}

// 编辑表单校验规则
const editRules = {
  nickname: [
    { required: true, message: '请输入账号昵称', trigger: 'blur' },
    { max: 50, message: '昵称长度不能超过 50 个字符', trigger: 'blur' },
  ],
  email: [
    { required: true, message: '请输入电子邮箱', trigger: 'blur' },
    { type: 'email', message: '邮箱格式不正确', trigger: 'blur' },
  ],
}

// 拉取用户资料
const fetchProfile = async () => {
  try {
    const res = await getProfile()
    const data = res && res.data ? res.data : res
    if (data && (data.username || data.email || data.nickname)) {
      profile.value = {
        username: data.username || '',
        email: data.email || '',
        nickname: data.nickname || '',
        avatar: data.avatar || '',
      }
      userStore.setUserInfo({ ...userStore.userInfo, ...data })
    }
  } catch {
    // 接口失败：保持 store 数据
  } finally {
    syncEditFormFromProfile()
  }
}

// 拉取历史规划
const fetchHistory = async () => {
  historyLoading.value = true
  try {
    const res = await getPlanHistory()
    let list = []
    if (Array.isArray(res)) {
      list = res
    } else if (res && Array.isArray(res.list)) {
      list = res.list
    } else if (res && Array.isArray(res.data)) {
      list = res.data
    } else if (res && res.data && Array.isArray(res.data.list)) {
      list = res.data.list
    }
    historyList.value = list
    // 重新拉取后回到第一页，避免页码越界
    currentPage.value = 1
  } catch {
    historyList.value = []
    currentPage.value = 1
  } finally {
    historyLoading.value = false
  }
}

// 分页切换
const handlePageChange = (page) => {
  currentPage.value = page
}

// 兼容字段提取
const getCity = (item) => item.city || item.destination || item.cityName || '未知城市'
const getDateRange = (item) => {
  const start = item.startDate || item.start_date || item.beginDate
  const end = item.endDate || item.end_date || item.finishDate
  if (start && end) return `${start} ~ ${end}`
  if (start) return start
  if (end) return end
  return '日期未设置'
}
const getCreatedAt = (item) => {
  return item.createdAt || item.createTime || item.created_at || item.gmtCreate || ''
}

// 头像上传：选择文件 → 校验 → 上传 Minio → 获取 URL → 预览
const handleAvatarChange = async (file) => {
  const isImage = ['image/jpeg', 'image/png', 'image/gif', 'image/webp'].includes(file.type)
  if (!isImage) {
    ElMessage.error('头像仅支持 JPG/PNG/GIF/WEBP 格式')
    return false
  }
  const isLt6M = file.size / 1024 / 1024 < 6
  if (!isLt6M) {
    ElMessage.error('头像大小不能超过 6MB')
    return false
  }

  avatarUploading.value = true
  try {
    const res = await uploadAvatar(file)
    const url = res && res.data ? res.data : res
    avatarPreview.value = url
    editForm.avatar = url
    ElMessage.success('头像上传成功，点击保存修改生效')
  } catch {
    // 错误已由拦截器统一提示
  } finally {
    avatarUploading.value = false
  }
  return false
}

// 保存资料修改：昵称、邮箱、头像一同提交
const handleSave = async () => {
  if (!editFormRef.value) return
  try {
    await editFormRef.value.validate()
  } catch {
    return
  }

  saving.value = true
  try {
    const payload = {
      nickname: editForm.nickname,
      email: editForm.email,
      avatar: editForm.avatar,
    }
    const res = await updateProfile(payload)
    // 后端返回更新后的完整资料
    const data = res && res.data ? res.data : res
    if (data) {
      profile.value = {
        username: data.username || profile.value.username,
        email: data.email || '',
        nickname: data.nickname || '',
        avatar: data.avatar || '',
      }
      userStore.setUserInfo({ ...userStore.userInfo, ...data })
    }
    ElMessage.success('资料更新成功')
  } catch {
    // 错误已由拦截器统一提示
  } finally {
    saving.value = false
  }
}

// 打开详情弹窗：获取完整规划数据
const handleViewDetail = async (item) => {
  detailItem.value = item
  detailVisible.value = true
  detailLoading.value = true
  fullPlanData.value = null

  try {
    const planId = item.planId || item.id
    if (planId) {
      const res = await getPlanResult(planId)
      fullPlanData.value = res.data || res
    }
  } catch {
    ElMessage.error('获取规划详情失败')
  } finally {
    detailLoading.value = false
  }
}

// 打开导出行程单弹窗
const handleOpenExport = (item) => {
  exportItem.value = item
  exportFormat.value = 'pdf'
  exportVisible.value = true
}

// 拼接导出文件名：行程名称_YYYYMMDD.后缀
const buildExportFilename = (item, format) => {
  const title = (item?.tripTitle || getCity(item) || '旅行行程单').replace(/[\\/:*?"<>|\s]+/g, '_')
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  const dateStr = `${d.getFullYear()}${pad(d.getMonth() + 1)}${pad(d.getDate())}`
  return `${title}_${dateStr}.${format === 'md' ? 'md' : 'pdf'}`
}

// 确认导出行程单：请求文档字节流 → 自动触发下载
const handleConfirmExport = async () => {
  const planId = exportItem.value?.planId || exportItem.value?.id
  if (!planId) return
  exporting.value = true
  try {
    const blob = await exportPlan(planId, exportFormat.value)
    // 触发浏览器下载
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = buildExportFilename(exportItem.value, exportFormat.value)
    document.body.appendChild(a)
    a.click()
    document.body.removeChild(a)
    URL.revokeObjectURL(url)
    ElMessage.success('行程单已导出')
    exportVisible.value = false
  } catch (e) {
    // 网络异常 / 数据不完整：解析后端返回的 JSON 错误体，给出友好提示
    let msg = '导出失败，请稍后重试'
    try {
      const errData = e.response?.data
      if (errData instanceof Blob) {
        const text = await errData.text()
        msg = JSON.parse(text).msg || msg
      }
    } catch {
      // 保持默认提示
    }
    ElMessage.error(msg)
  } finally {
    exporting.value = false
  }
}

// 跳转到完整规划结果页面
const goToPlanResult = (planId) => {
  if (planId) {
    router.push({ path: '/checklist', query: { planId } })
  }
}

// 删除历史规划
const handleDeletePlan = async (item) => {
  const planId = item.planId || item.id
  if (!planId) return

  try {
    await ElMessageBox.confirm(
      `确定要删除"${item.tripTitle || getCity(item)}"的规划吗？`,
      '删除确认',
      {
        confirmButtonText: '删除',
        cancelButtonText: '取消',
        type: 'warning',
      }
    )

    await deletePlan(planId)
    ElMessage.success('删除成功')
    // 重新加载历史列表
    await fetchHistory()
  } catch (e) {
    if (e !== 'cancel') {
      // 错误已由拦截器统一提示
    }
  }
}

// 获取预算总额
const getTotalBudget = (budget) => {
  if (!budget) return 0
  return (budget.tickets || 0) + (budget.hotel || 0) + (budget.food || 0) + (budget.transport || 0)
}

const handleLogout = async () => {
  try {
    await ElMessageBox.confirm('确定要退出登录吗？', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning',
    })
    userStore.logout()
    router.push('/login')
  } catch {
    // 用户取消
  }
}

onMounted(() => {
  syncEditFormFromProfile()
  fetchProfile()
  fetchHistory()
})
</script>

<template>
  <div class="user-center">
    <!-- 用户信息卡片 -->
    <el-card class="center-card profile-card" shadow="never">
      <div class="profile-summary">
        <el-upload
          class="avatar-uploader"
          :show-file-list="false"
          :before-upload="handleAvatarChange"
          accept="image/jpeg,image/png,image/gif,image/webp"
        >
          <div class="avatar-wrapper" v-loading="avatarUploading">
            <el-avatar v-if="avatarPreview" :size="90" :src="avatarPreview" class="profile-avatar" />
            <el-avatar v-else :size="90" class="profile-avatar">{{ avatarText }}</el-avatar>
            <div class="avatar-overlay">
              <el-icon><Plus /></el-icon>
              <span>更换</span>
            </div>
          </div>
        </el-upload>
        <div class="profile-name">{{ displayName }}</div>
        <div class="profile-email">{{ displayEmail }}</div>
      </div>
    </el-card>

    <!-- 资料编辑区 -->
    <el-card class="center-card" shadow="never">
      <template #header>
        <h2 class="card-title">资料编辑</h2>
      </template>

      <el-form
        ref="editFormRef"
        :model="editForm"
        :rules="editRules"
        label-position="top"
      >
        <el-form-item label="账号昵称" prop="nickname">
          <el-input
            v-model="editForm.nickname"
            placeholder="请输入账号昵称"
            clearable
            class="full-width"
          />
        </el-form-item>

        <el-form-item label="电子邮箱" prop="email">
          <el-input
            v-model="editForm.email"
            placeholder="请输入电子邮箱"
            clearable
            class="full-width"
          />
        </el-form-item>

        <el-button
          type="primary"
          :loading="saving"
          @click="handleSave"
        >
          保存修改
        </el-button>
      </el-form>
    </el-card>

    <!-- 历史旅行规划 -->
    <el-card class="center-card" shadow="never">
      <template #header>
        <h2 class="card-title">历史旅行规划</h2>
      </template>

      <div v-loading="historyLoading" class="history-wrapper">
        <template v-if="historyList.length">
          <div
            v-for="(item, index) in pagedHistory"
            :key="item.id ?? item.planId ?? index"
            class="history-item"
          >
            <div class="history-info">
              <div class="history-city">{{ getCity(item) }}</div>
              <div class="history-date">{{ getDateRange(item) }}</div>
              <div class="history-created" v-if="getCreatedAt(item)">
                创建于 {{ getCreatedAt(item) }}
              </div>
            </div>
            <div class="history-actions">
              <el-button
                type="primary"
                plain
                size="small"
                @click="handleViewDetail(item)"
              >
                查看详情
              </el-button>
              <el-button
                type="success"
                plain
                size="small"
                :icon="Download"
                @click="handleOpenExport(item)"
              >
                导出
              </el-button>
              <el-button
                type="danger"
                plain
                size="small"
                :icon="Delete"
                @click="handleDeletePlan(item)"
              >
                删除
              </el-button>
            </div>
          </div>

          <!-- 分页器：每页 3 条 -->
          <el-pagination
            v-model:current-page="currentPage"
            :page-size="pageSize"
            :total="historyList.length"
            layout="prev, pager, next, jumper, total"
            class="history-pagination"
            @current-change="handlePageChange"
          />
        </template>

        <el-empty
          v-else-if="!historyLoading"
          description="暂无历史规划"
        />
      </div>
    </el-card>

    <!-- 退出登录 -->
    <div class="logout-bar">
      <el-button
        type="danger"
        plain
        size="large"
        @click="handleLogout"
      >
        <el-icon class="logout-icon"><SwitchButton /></el-icon>
        退出登录
      </el-button>
    </div>

    <!-- 规划详情弹窗 -->
    <el-dialog
      v-model="detailVisible"
      :title="fullPlanData?.tripTitle || (detailItem ? `${getCity(detailItem)} 行程详情` : '行程详情')"
      width="800px"
      align-center
      class="plan-detail-dialog"
    >
      <div v-loading="detailLoading" class="plan-detail-content">
        <template v-if="fullPlanData">
          <!-- 行程概览 -->
          <div class="detail-section">
            <h4 class="section-title">行程概览</h4>
            <div class="overview-grid">
              <div class="overview-item">
                <span class="overview-label">日期范围</span>
                <span class="overview-value">{{ fullPlanData.dateRange || getDateRange(detailItem) }}</span>
              </div>
              <div class="overview-item">
                <span class="overview-label">旅行地点</span>
                <span class="overview-value">{{ fullPlanData.locations?.join('、') || getCity(detailItem) }}</span>
              </div>
              <div class="overview-item">
                <span class="overview-label">总预算</span>
                <span class="overview-value budget-value">{{ getTotalBudget(fullPlanData.budget) }} 元</span>
              </div>
            </div>
          </div>

          <!-- 旅行提示 -->
          <div class="detail-section" v-if="fullPlanData.travelTips">
            <h4 class="section-title">旅行提示</h4>
            <div class="tips-content">{{ fullPlanData.travelTips }}</div>
          </div>

          <!-- 预算明细 -->
          <div class="detail-section" v-if="fullPlanData.budget">
            <h4 class="section-title">预算明细</h4>
            <div class="budget-grid">
              <div class="budget-item">
                <span class="budget-icon">🎫</span>
                <span class="budget-label">门票</span>
                <span class="budget-amount">{{ fullPlanData.budget.tickets || 0 }} 元</span>
              </div>
              <div class="budget-item">
                <span class="budget-icon">🏨</span>
                <span class="budget-label">酒店</span>
                <span class="budget-amount">{{ fullPlanData.budget.hotel || 0 }} 元</span>
              </div>
              <div class="budget-item">
                <span class="budget-icon">🍜</span>
                <span class="budget-label">餐饮</span>
                <span class="budget-amount">{{ fullPlanData.budget.food || 0 }} 元</span>
              </div>
              <div class="budget-item">
                <span class="budget-icon">🚗</span>
                <span class="budget-label">交通</span>
                <span class="budget-amount">{{ fullPlanData.budget.transport || 0 }} 元</span>
              </div>
            </div>
          </div>

          <!-- 每日行程 -->
          <div class="detail-section" v-if="fullPlanData.dailyItinerary?.length">
            <h4 class="section-title">每日行程</h4>
            <div class="itinerary-list">
              <div
                v-for="day in fullPlanData.dailyItinerary"
                :key="day.day"
                class="itinerary-day"
              >
                <div class="day-header">
                  <span class="day-badge">第{{ day.day }}天</span>
                  <span class="day-title">{{ day.title }}</span>
                  <span class="day-date">{{ day.date }}</span>
                </div>
                <div class="day-body">
                  <div class="day-attractions" v-if="day.attractions?.length">
                    <div class="attraction-item" v-for="(attr, idx) in day.attractions" :key="idx">
                      <span class="attraction-name">{{ attr.name }}</span>
                      <span class="attraction-address" v-if="attr.address"> - {{ attr.address }}</span>
                    </div>
                  </div>
                  <div class="day-info">
                    <div class="info-row" v-if="day.food">
                      <span class="info-label">🍽️ 餐饮</span>
                      <span class="info-value">{{ day.food }}</span>
                    </div>
                    <div class="info-row" v-if="day.accommodation">
                      <span class="info-label">🏨 住宿</span>
                      <span class="info-value">{{ day.accommodation }}</span>
                    </div>
                    <div class="info-row" v-if="day.transport">
                      <span class="info-label">🚗 交通</span>
                      <span class="info-value">{{ day.transport }}</span>
                    </div>
                    <div class="info-row" v-if="day.tips">
                      <span class="info-label">💡 建议</span>
                      <span class="info-value">{{ day.tips }}</span>
                    </div>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </template>

        <!-- 加载失败时显示基础信息 -->
        <template v-else-if="!detailLoading && detailItem">
          <div class="detail-section">
            <h4 class="section-title">基础信息</h4>
            <div class="overview-grid">
              <div class="overview-item">
                <span class="overview-label">城市</span>
                <span class="overview-value">{{ getCity(detailItem) }}</span>
              </div>
              <div class="overview-item">
                <span class="overview-label">日期</span>
                <span class="overview-value">{{ getDateRange(detailItem) }}</span>
              </div>
              <div class="overview-item">
                <span class="overview-label">人数</span>
                <span class="overview-value">{{ detailItem.travelers || '-' }} 人</span>
              </div>
              <div class="overview-item">
                <span class="overview-label">预算</span>
                <span class="overview-value">{{ detailItem.budget || '-' }} 元</span>
              </div>
            </div>
          </div>
        </template>
      </div>

      <template #footer>
        <div class="dialog-footer">
          <el-button @click="detailVisible = false">关闭</el-button>
          <el-button
            type="primary"
            :icon="View"
            @click="goToPlanResult(detailItem?.planId || detailItem?.id)"
          >
            查看完整规划
          </el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 导出行程单弹窗 -->
    <el-dialog
      v-model="exportVisible"
      title="导出行程单"
      width="440px"
      align-center
      class="export-dialog"
    >
      <div class="export-dialog-body">
        <div class="export-plan-name">
          {{ exportItem?.tripTitle || (exportItem ? getCity(exportItem) : '') }}
        </div>
        <el-radio-group v-model="exportFormat" class="export-format-group">
          <el-radio value="pdf">PDF 文档（推荐）</el-radio>
          <el-radio value="md">Markdown 文档</el-radio>
        </el-radio-group>
        <div class="export-tip">
          将导出该行程的完整内容（行程概览、每日行程、交通、住宿、餐饮、备注），文件名格式：行程名称_日期.后缀
        </div>
      </div>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="exportVisible = false">取消</el-button>
          <el-button
            type="primary"
            :loading="exporting"
            @click="handleConfirmExport"
          >
            {{ exporting ? '正在生成...' : '确认导出' }}
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.user-center {
  max-width: 800px;
  margin: 0 auto;
}

/* 卡片 */
.center-card {
  margin-bottom: var(--spacing-lg);
  border-radius: var(--radius-lg);
  border: 1px solid var(--color-border);
  box-shadow: var(--shadow-sm);
}

.card-title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: var(--color-text-primary);
}

/* 用户信息卡片 */
.profile-card {
  padding: var(--spacing-xl) 0;
}

.profile-card :deep(.el-card__body) {
  padding: var(--spacing-xl) var(--spacing-md);
}

.profile-summary {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--spacing-sm);
}

/* 头像上传 */
.avatar-uploader {
  display: inline-block;
  cursor: pointer;
}

.avatar-wrapper {
  position: relative;
  width: 90px;
  height: 90px;
  border-radius: 50%;
  overflow: hidden;
}

.profile-avatar {
  display: block;
  background-color: var(--color-primary);
  color: #ffffff;
  font-size: 32px;
  font-weight: 600;
}

/* 头像悬浮遮罩：提示可更换 */
.avatar-overlay {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
  background: rgba(0, 0, 0, 0.5);
  color: #ffffff;
  font-size: 12px;
  opacity: 0;
  transition: opacity 0.25s ease;
  border-radius: 50%;
}

.avatar-overlay .el-icon {
  font-size: 20px;
}

.avatar-wrapper:hover .avatar-overlay {
  opacity: 1;
}

.profile-name {
  margin-top: var(--spacing-sm);
  font-size: 20px;
  font-weight: 600;
  color: var(--color-text-primary);
}

.profile-email {
  font-size: 14px;
  color: var(--color-text-secondary);
}

/* 表单 */
.full-width {
  width: 100%;
}

/* 历史规划列表 */
.history-wrapper {
  min-height: 80px;
}

.history-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: var(--spacing-md);
  border-radius: var(--radius-md);
  transition: background-color 0.2s ease;
  cursor: default;
}

.history-item + .history-item {
  margin-top: var(--spacing-xs);
}

.history-item:hover {
  background-color: #f2f3f5;
}

.history-info {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.history-actions {
  display: flex;
  gap: 8px;
  flex-shrink: 0;
}

.history-city {
  font-size: 15px;
  font-weight: 600;
  color: var(--color-text-primary);
}

.history-date {
  font-size: 13px;
  color: var(--color-text-regular);
}

.history-created {
  font-size: 12px;
  color: var(--color-text-secondary);
}

/* 历史规划分页器 */
.history-pagination {
  display: flex;
  justify-content: center;
  margin-top: var(--spacing-md);
  padding-top: var(--spacing-md);
  border-top: 1px solid var(--color-border);
}

/* 退出登录 */
.logout-bar {
  display: flex;
  justify-content: center;
  padding: var(--spacing-sm) 0 var(--spacing-lg);
}

.logout-icon {
  margin-right: 4px;
}

/* 规划详情弹窗 */
.plan-detail-content {
  max-height: 65vh;
  overflow-y: auto;
  padding: 0 4px;
}

.detail-section {
  margin-bottom: 24px;
}

.detail-section:last-child {
  margin-bottom: 0;
}

.section-title {
  margin: 0 0 16px;
  font-size: 16px;
  font-weight: 600;
  color: var(--color-text-primary);
  padding-bottom: 8px;
  border-bottom: 2px solid var(--color-primary);
}

/* 行程概览 */
.overview-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
  gap: 12px;
}

.overview-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 12px;
  background: #f8f9fa;
  border-radius: 8px;
}

.overview-label {
  font-size: 12px;
  color: var(--color-text-secondary);
}

.overview-value {
  font-size: 14px;
  font-weight: 500;
  color: var(--color-text-primary);
}

.budget-value {
  color: #e6a23c;
  font-size: 16px;
}

/* 旅行提示 */
.tips-content {
  padding: 12px;
  background: #fdf6ec;
  border-radius: 8px;
  font-size: 14px;
  line-height: 1.6;
  color: #8c6b2f;
}

/* 预算明细 */
.budget-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 12px;
}

.budget-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 16px 12px;
  background: #f8f9fa;
  border-radius: 8px;
  text-align: center;
}

.budget-icon {
  font-size: 24px;
}

.budget-label {
  font-size: 12px;
  color: var(--color-text-secondary);
}

.budget-amount {
  font-size: 15px;
  font-weight: 600;
  color: var(--color-text-primary);
}

/* 每日行程 */
.itinerary-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.itinerary-day {
  border: 1px solid var(--color-border);
  border-radius: 12px;
  overflow: hidden;
}

.day-header {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 16px;
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
  color: #ffffff;
}

.day-badge {
  flex-shrink: 0;
  padding: 4px 10px;
  background: rgba(255, 255, 255, 0.2);
  border-radius: 12px;
  font-size: 12px;
  font-weight: 600;
}

.day-title {
  flex: 1;
  font-size: 15px;
  font-weight: 600;
}

.day-date {
  font-size: 13px;
  opacity: 0.9;
}

.day-body {
  padding: 16px;
}

.day-attractions {
  margin-bottom: 12px;
}

.attraction-item {
  padding: 8px 0;
  border-bottom: 1px dashed #ebeef5;
}

.attraction-item:last-child {
  border-bottom: none;
}

.attraction-name {
  font-weight: 500;
  color: var(--color-text-primary);
}

.attraction-address {
  font-size: 13px;
  color: var(--color-text-secondary);
}

.day-info {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.info-row {
  display: flex;
  gap: 12px;
  font-size: 14px;
  line-height: 1.6;
}

.info-label {
  flex-shrink: 0;
  width: 70px;
  color: var(--color-text-secondary);
}

.info-value {
  flex: 1;
  color: var(--color-text-primary);
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}

/* 响应式 */
@media (max-width: 767px) {
  .user-center {
    max-width: 100%;
  }

  .profile-card :deep(.el-card__body) {
    padding: var(--spacing-lg) var(--spacing-sm);
  }

  .history-item {
    flex-direction: column;
    align-items: flex-start;
    gap: var(--spacing-sm);
  }

  .budget-grid {
    grid-template-columns: repeat(2, 1fr);
  }

  .overview-grid {
    grid-template-columns: 1fr;
  }

  .day-header {
     flex-wrap: wrap;
   }
 }

/* 导出行程单弹窗 */
.export-dialog-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.export-plan-name {
  font-size: 15px;
  font-weight: 600;
  color: var(--color-text-primary);
  padding-bottom: 12px;
  border-bottom: 1px dashed var(--color-border);
}

.export-format-group {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 10px;
}

.export-tip {
  font-size: 12px;
  line-height: 1.6;
  color: var(--color-text-secondary);
  background: #f7f8fa;
  border-radius: 8px;
  padding: 10px 12px;
}
</style>
