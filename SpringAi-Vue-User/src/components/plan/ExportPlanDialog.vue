<script setup>
import { ref, computed } from 'vue'
import { ElMessage } from 'element-plus'
import { exportPlan } from '../../api/plan'

const props = defineProps({
  visible: {
    type: Boolean,
    default: false,
  },
  planItem: {
    type: Object,
    default: null,
  },
})

const emit = defineEmits(['update:visible', 'export-success', 'export-error'])

const exportFormat = ref('pdf')
const exporting = ref(false)

const planName = computed(() => {
  return props.planItem?.tripTitle || (props.planItem ? getCity(props.planItem) : '')
})

const getCity = (item) => item?.city || item?.destination || item?.cityName || '未知城市'

const buildExportFilename = (item, format) => {
  const title = (item?.tripTitle || getCity(item) || '旅行行程单').replace(/[\\/:*?"<>|\s]+/g, '_')
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  const dateStr = `${d.getFullYear()}${pad(d.getMonth() + 1)}${pad(d.getDate())}`
  return `${title}_${dateStr}.${format === 'md' ? 'md' : 'pdf'}`
}

const handleClose = () => {
  emit('update:visible', false)
}

const handleConfirmExport = async () => {
  const planId = props.planItem?.planId || props.planItem?.id
  if (!planId) return
  exporting.value = true
  try {
    const blob = await exportPlan(planId, exportFormat.value)
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = buildExportFilename(props.planItem, exportFormat.value)
    document.body.appendChild(a)
    a.click()
    document.body.removeChild(a)
    URL.revokeObjectURL(url)
    ElMessage.success('行程单已导出')
    emit('export-success', { planId, format: exportFormat.value })
    handleClose()
  } catch (e) {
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
    emit('export-error', { error: e, message: msg })
  } finally {
    exporting.value = false
  }
}
</script>

<template>
  <el-dialog
    :model-value="visible"
    title="导出行程单"
    width="440px"
    align-center
    class="export-dialog"
    @update:model-value="(val) => emit('update:visible', val)"
  >
    <div class="export-dialog-body">
      <div class="export-plan-name">
        {{ planName }}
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
        <el-button @click="handleClose">取消</el-button>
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
</template>

<style scoped>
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

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}
</style>
