<script setup>
/**
 * AllAttractionsMap 全部景点总览大地图组件
 *
 * <p>功能：
 * <ul>
 *   <li>接收扁平的景点列表 props.attractions（含 theme/address/date/intro）</li>
 *   <li>批量调用 AMap Geocoder 解析经纬度</li>
 *   <li>在单个大地图上标出所有景点的位置（按日期分组样式）</li>
 *   <li>支持地图拖动、缩放，点击 marker 弹窗显示详情</li>
 *   <li>全部解析完成后自动 setFitView 适应所有标记</li>
 * </ul>
 *
 * <p>使用：在 ChecklistView.vue 中 MapPoints 卡片下方嵌入
 * <pre>
 *   &lt;AllAttractionsMap :attractions="allAttractions" /&gt;
 * </pre>
 */
import { ref, computed, onMounted, onBeforeUnmount, watch, shallowRef, nextTick } from 'vue'
import { useAmap, geocodeBatch, isCoord } from '../../composables/useAmap'

const props = defineProps({
  /**
   * 全部景点列表（扁平化）
   * 每项：{ theme, address, intro, date }
   * - theme: 主题分类
   * - address: 详细地址
   * - intro: 简介
   * - date: 所属日期（YYYY-MM-DD）
   */
  attractions: { type: Array, default: () => [] },
  /**
   * 景点主题配色表
   * key=theme, value=颜色（用于按主题给 marker 着色）
   * 未匹配时使用默认色
   */
  themeColors: {
    type: Object,
    default: () => ({}),
  },
})

const mapContainer = ref(null)
const mapInstance = shallowRef(null)
const markersRef = shallowRef([]) // 所有 Marker 实例
const infoWindowInstance = shallowRef(null)

// 状态：loading | ready | no-key | empty | failed
const status = ref('loading')
// 解析进度：已成功解析的标记数
const resolvedCount = ref(0)
const totalCount = computed(() => props.attractions.length)

// 主题默认色
const DEFAULT_COLORS = ['#4f8cff', '#67c23a', '#e6a23c', '#f56c6c', '#9b59b6', '#1abc9c']

function pickColor(theme, index) {
  if (theme && props.themeColors[theme]) return props.themeColors[theme]
  return DEFAULT_COLORS[index % DEFAULT_COLORS.length]
}

function escapeHtml(s) {
  return String(s || '').replace(/[&<>"']/g, (c) => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;',
  }[c]))
}

// 确保容器有实际尺寸（懒加载时容器可能尺寸为 0，AMap 无法渲染）
async function ensureContainerSize(timeout = 5000) {
  const start = Date.now()
  while (Date.now() - start < timeout) {
    const el = mapContainer.value
    if (el && el.offsetWidth > 0 && el.offsetHeight > 0) {
      return true
    }
    await new Promise((r) => setTimeout(r, 100))
  }
  return false
}

async function initAll() {
  if (!props.attractions.length) {
    status.value = 'empty'
    return
  }

  // 等待容器有尺寸，避免 AMap 在 0 尺寸容器上初始化失败
  const hasSize = await ensureContainerSize()
  if (!mapContainer.value) {
    status.value = 'failed'
    return
  }
  if (!hasSize) {
    console.warn('[AllAttractionsMap] 容器长时间无尺寸，放弃初始化')
    status.value = 'failed'
    return
  }

  const AMap = await useAmap()
  if (!AMap) {
    status.value = 'no-key'
    return
  }

  // 分离已有后端坐标的景点与缺失坐标的景点（旧数据/未解析成功需本地 geocode）
  const knownItems = []
  const unknownItems = []
  props.attractions.forEach((a) => {
    if (isCoord(a.lng) && isCoord(a.lat)) {
      knownItems.push({ item: a, location: { lng: Number(a.lng), lat: Number(a.lat) } })
    } else {
      unknownItems.push(a)
    }
  })

  // 仅对缺失坐标的景点做本地地理编码（内部已串行限流 + 失败重试）
  const missingResults = unknownItems.length
    ? await geocodeBatch(unknownItems.map((a) => ({ address: a.address, city: a.city })))
    : []

  // 等待 DOM 更新后再初始化地图，确保容器已有尺寸
  await nextTick()
  if (!mapContainer.value) {
    status.value = 'failed'
    return
  }

  // 合并后端坐标与本地解析结果，过滤掉解析失败的项
  const resolved = [...knownItems, ...missingResults.filter((r) => r.location)]

  if (resolved.length === 0) {
    status.value = 'failed'
    return
  }

  resolvedCount.value = resolved.length

  // 默认中心：第一个成功解析的坐标
  const first = resolved[0].location
  const map = new AMap.Map(mapContainer.value, {
    zoom: 12,
    center: [first.lng, first.lat],
    viewMode: '2D',
    // 大地图支持拖动、滚轮缩放、双击放大、键盘
    dragEnable: true,
    scrollWheel: true,
    doubleClickZoom: true,
    keyboardEnable: true,
    // 显示 3D 控件（缩放按钮、指南针）
    showLabel: true,
  })

  // 添加工具条（缩放按钮 + 比例尺）
  map.addControl(new AMap.ToolBar({ position: 'RB' }))

  // 公共信息窗体（单例复用）
  const infoWindow = new AMap.InfoWindow({
    autoMove: true,
    offset: new AMap.Pixel(0, -34),
  })
  infoWindowInstance.value = infoWindow

  // 为每个解析成功的景点创建 marker
  const allMarkers = resolved.map((r, idx) => {
    const item = r.item
    const loc = r.location
    const color = pickColor(item.theme, idx)
    const markerContent = `
      <div style="position:relative;display:flex;flex-direction:column;align-items:center;">
        <div style="
          background:${color};
          color:#fff;
          font-size:12px;
          font-weight:600;
          padding:2px 8px;
          border-radius:10px;
          white-space:nowrap;
          box-shadow:0 2px 6px rgba(0,0,0,0.2);
          border:2px solid #fff;
        ">${idx + 1}</div>
        <div style="
          width:0;height:0;
          border-left:6px solid transparent;
          border-right:6px solid transparent;
          border-top:8px solid ${color};
          margin-top:-1px;
        "></div>
      </div>`
    const marker = new AMap.Marker({
      position: [loc.lng, loc.lat],
      content: markerContent,
      offset: new AMap.Pixel(-22, -38),
      title: item.theme,
      extData: { item, index: idx },
    })
    // 点击弹窗
    marker.on('click', () => {
      const html = `<div style="padding:8px 12px;font-size:13px;line-height:1.6;max-width:240px;">
        <div style="font-size:14px;font-weight:600;color:${color};margin-bottom:4px;">
          ${idx + 1}. ${escapeHtml(item.theme || '景点')}
        </div>
        ${item.date ? `<div style="color:#999;font-size:12px;margin-bottom:4px;">${escapeHtml(item.date)}</div>` : ''}
        <div style="color:#666;margin-bottom:4px;">${escapeHtml(item.address || '')}</div>
        ${item.intro ? `<div style="color:#888;font-size:12px;">${escapeHtml(item.intro)}</div>` : ''}
      </div>`
      infoWindow.setContent(html)
      infoWindow.open(map, marker.getPosition())
    })
    return marker
  })

  map.add(allMarkers)
  markersRef.value = allMarkers

  // 自适应所有标记
  if (allMarkers.length > 1) {
    map.setFitView(allMarkers, false, [60, 60, 60, 60])
  } else {
    map.setZoomAndCenter(14, allMarkers[0].getPosition())
  }

  mapInstance.value = map
  status.value = 'ready'
}

onMounted(() => {
  initAll()
})

watch(
  () => props.attractions,
  () => {
    destroyMap()
    resolvedCount.value = 0
    status.value = 'loading'
    initAll()
  },
  { deep: true },
)

function destroyMap() {
  if (mapInstance.value) {
    mapInstance.value.destroy()
    mapInstance.value = null
  }
  markersRef.value = []
  infoWindowInstance.value = null
}

onBeforeUnmount(() => {
  destroyMap()
})
</script>

<template>
  <el-card class="all-map-card" shadow="never">
    <template #header>
      <div class="card-header">
        <el-icon class="header-icon"><MapLocation /></el-icon>
        <span class="header-title">全部景点地图总览</span>
        <span v-if="status === 'ready'" class="resolved-tag">
          已标注 {{ resolvedCount }} / {{ totalCount }} 个景点
        </span>
      </div>
    </template>

    <div class="all-map-wrapper">
      <div ref="mapContainer" class="all-map-container"></div>

      <!-- 加载中：骨架 + 进度提示 -->
      <div v-if="status === 'loading'" class="all-map-mask loading">
        <el-icon class="is-loading"><Loading /></el-icon>
        <span>正在解析景点位置...</span>
        <span v-if="totalCount" class="progress">{{ resolvedCount }} / {{ totalCount }}</span>
      </div>

      <!-- 未配置 Key -->
      <div v-else-if="status === 'no-key'" class="all-map-mask no-key">
        <el-icon><Warning /></el-icon>
        <span>未配置高德地图 API Key</span>
        <small>请在项目根目录 .env.development 中配置 VITE_AMAP_KEY 后重启 dev server</small>
      </div>

      <!-- 空数据 -->
      <div v-else-if="status === 'empty'" class="all-map-mask empty">
        <el-icon><LocationInformation /></el-icon>
        <span>暂无景点数据</span>
      </div>

      <!-- 解析失败 -->
      <div v-else-if="status === 'failed'" class="all-map-mask failed">
        <el-icon><CircleClose /></el-icon>
        <span>景点位置解析失败</span>
        <small>请检查地址是否包含城市信息（如"厦门市..."）</small>
      </div>

      <!-- 已就绪：使用提示 -->
      <div v-if="status === 'ready'" class="map-tips">
        <el-icon><InfoFilled /></el-icon>
        <span>地图可拖动；点击标记查看景点详情</span>
      </div>
    </div>
  </el-card>
</template>

<style scoped>
.all-map-card {
  border-radius: var(--radius-lg);
  border: 1px solid var(--color-border);
}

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

.resolved-tag {
  margin-left: auto;
  font-size: 12px;
  color: var(--color-text-secondary);
  background-color: #f0f5ff;
  padding: 2px 10px;
  border-radius: 10px;
  border: 1px solid #d6e4ff;
}

.all-map-wrapper {
  position: relative;
  width: 100%;
  height: 460px;
  border-radius: var(--radius-md);
  overflow: hidden;
  background-color: #f5f7fa;
  border: 1px solid var(--color-border);
}

.all-map-container {
  width: 100%;
  height: 100%;
}

.all-map-mask {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  font-size: 14px;
  color: var(--color-text-secondary);
  background-color: rgba(245, 247, 250, 0.94);
  z-index: 1;
}

.all-map-mask .el-icon {
  font-size: 28px;
}

.all-map-mask small {
  font-size: 12px;
  color: var(--color-text-secondary);
  opacity: 0.8;
}

.all-map-mask.loading .el-icon {
  color: var(--color-primary);
  animation: rotating 1.5s linear infinite;
}

.all-map-mask.loading .progress {
  margin-top: 4px;
  font-size: 12px;
  color: var(--color-primary);
  background-color: #fff;
  padding: 2px 12px;
  border-radius: 10px;
  border: 1px solid #d6e4ff;
}

.all-map-mask.no-key {
  color: #e6a23c;
}

.all-map-mask.no-key .el-icon {
  color: #e6a23c;
}

.all-map-mask.failed {
  color: #f56c6c;
}

.all-map-mask.failed .el-icon {
  color: #f56c6c;
}

.map-tips {
  position: absolute;
  bottom: 12px;
  left: 12px;
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: #fff;
  background-color: rgba(0, 0, 0, 0.55);
  padding: 4px 10px;
  border-radius: 12px;
  z-index: 1;
  pointer-events: none;
}

@keyframes rotating {
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}
</style>
