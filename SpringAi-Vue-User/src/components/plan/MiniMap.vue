<script setup>
/**
 * MiniMap 单个景点小地图组件
 *
 * <p>功能：
 * <ul>
 *   <li>优先使用后端地理编码回填的 lat/lng 直接初始化地图（无 geocode 开销）</li>
 *   <li>lat/lng 缺失（旧数据）时回退到 AMap Geocoder 本地解析</li>
 *   <li>IntersectionObserver 懒加载：仅进入视口时创建地图实例，离开视口立即销毁，
 *       避免页面同时存在大量 AMap.Map 实例导致浏览器卡顿</li>
 * </ul>
 *
 * <p>使用：在 MapPoints.vue 列表中每个景点卡片里嵌入
 * <pre>
 *   &lt;MiniMap :address="attr.address" :title="attr.theme" :lng="attr.lng" :lat="attr.lat" /&gt;
 * </pre>
 */
import { ref, onMounted, onBeforeUnmount, watch, shallowRef } from 'vue'
import { useAmap, geocode, isCoord } from '../../composables/useAmap'

const props = defineProps({
  // 景点地址，用于地理编码（如 "厦门市思明区鼓浪屿"）；后端已回填坐标时仅作展示用途
  address: { type: String, default: '' },
  // 景点主题/名称，用于 marker 弹窗展示
  title: { type: String, default: '' },
  // 限定城市（可选），不传则使用 '全国'
  city: { type: String, default: '' },
  // 初始缩放级别，默认 14（街道级）
  zoom: { type: Number, default: 14 },
  // 后端地理编码回填的经纬度；缺失（旧数据/解析失败）时回退到本地 geocode
  lng: { type: Number, default: null },
  lat: { type: Number, default: null },
})

const wrapperRef = ref(null)
const mapContainer = ref(null)
// 使用 shallowRef 避免 Vue 对 AMap 实例做深度响应式代理（性能）
const mapInstance = shallowRef(null)
const markerInstance = shallowRef(null)
const infoWindowInstance = shallowRef(null)
// 状态：idle | loading | ready | no-key | failed
const status = ref('idle')

// 重试标识：每次重试时自增，触发 watch 重新初始化
const retryTick = ref(0)

// 初始化序号：destroy/重新初始化时自增，用于取消过期的异步初始化流程
let initSeq = 0
// 当前是否处于视口内（懒加载判断）
let isVisible = false
let observer = null

onMounted(() => {
  // 懒加载：进入视口（提前 200px 预加载）才创建地图实例，离开视口立即销毁
  observer = new IntersectionObserver(
    (entries) => {
      isVisible = entries[0]?.isIntersecting
      if (isVisible) {
        if (!mapInstance.value && status.value !== 'loading') {
          initMapFlow()
        }
      } else {
        destroyMap()
      }
    },
    { rootMargin: '200px 0px' },
  )
  if (wrapperRef.value) observer.observe(wrapperRef.value)
})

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

async function initMapFlow() {
  const seq = ++initSeq
  status.value = 'loading'

  if (!props.address) {
    status.value = 'failed'
    return
  }

  // 等待容器有尺寸，避免 AMap 在 0 尺寸容器上初始化失败
  const hasSize = await ensureContainerSize()
  if (seq !== initSeq) return // 初始化期间被销毁/重新初始化，丢弃过期流程
  if (!mapContainer.value) {
    status.value = 'failed'
    return
  }
  if (!hasSize) {
    console.warn('[MiniMap] 容器长时间无尺寸，放弃初始化：', props.address)
    status.value = 'failed'
    return
  }

  const AMap = await useAmap()
  if (seq !== initSeq) return
  if (!AMap) {
    status.value = 'no-key'
    return
  }

  // 优先使用后端回填坐标（无解析开销）；缺失时回退到本地 geocode
  let loc
  if (isCoord(props.lng) && isCoord(props.lat)) {
    loc = { lng: Number(props.lng), lat: Number(props.lat), address: props.address }
  } else {
    loc = await geocode(props.address, props.city)
  }
  if (seq !== initSeq) return
  if (!loc) {
    status.value = 'failed'
    return
  }

  // 异步操作期间组件可能已卸载，检查容器引用
  if (!mapContainer.value) {
    status.value = 'failed'
    return
  }

  // 初始化地图
  const map = new AMap.Map(mapContainer.value, {
    zoom: props.zoom,
    center: [loc.lng, loc.lat],
    // 关闭部分交互控件，避免小地图过载
    viewMode: '2D',
    // 允许拖动（默认就是 true，显式声明便于阅读）
    dragEnable: true,
    // 允许滚轮缩放
    scrollWheel: false, // 小地图禁用滚轮，避免与页面滚动冲突
    // 允许双击放大（默认 true，小地图可保留）
    doubleClickZoom: true,
    // 关闭键盘操作
    keyboardEnable: false,
  })

  // 在景点位置打 marker
  const marker = new AMap.Marker({
    position: [loc.lng, loc.lat],
    title: props.title || props.address,
  })
  map.add(marker)

  // 信息窗体
  const infoWindow = new AMap.InfoWindow({
    content: `<div style="padding:6px 10px;font-size:13px;line-height:1.5;">
                 <div style="font-weight:600;color:#333;">${escapeHtml(props.title || '景点')}</div>
                 <div style="color:#666;margin-top:2px;">${escapeHtml(props.address)}</div>
               </div>`,
    offset: new AMap.Pixel(0, -32),
  })
  marker.on('click', () => {
    infoWindow.open(map, marker.getPosition())
  })

  mapInstance.value = map
  markerInstance.value = marker
  infoWindowInstance.value = infoWindow
  status.value = 'ready'
}

// 监听 props 变化：地址/标题/坐标变更时重新渲染（仅当在视口内时立即初始化，否则交给 observer）
watch(
  () => [props.address, props.title, props.city, props.lng, props.lat, retryTick.value],
  ([newAddr, , , newLng, newLat], [oldAddr, , , oldLng, oldLat]) => {
    if (newAddr === oldAddr && newLng === oldLng && newLat === oldLat && !retryTick.value) return
    destroyMap()
    status.value = 'idle'
    if (isVisible) initMapFlow()
  },
)

function destroyMap() {
  // 使进行中的异步初始化流程失效
  initSeq++
  if (mapInstance.value) {
    mapInstance.value.destroy()
    mapInstance.value = null
  }
  markerInstance.value = null
  infoWindowInstance.value = null
}

// 用户手动重试
function handleRetry() {
  retryTick.value++
}

onBeforeUnmount(() => {
  if (observer) {
    observer.disconnect()
    observer = null
  }
  destroyMap()
})

function escapeHtml(s) {
  return String(s || '').replace(/[&<>"']/g, (c) => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;',
  }[c]))
}
</script>

<template>
  <div ref="wrapperRef" class="mini-map-wrapper">
    <!-- 地图容器：固定尺寸，超出隐藏 -->
    <div ref="mapContainer" class="mini-map-container"></div>

    <!-- 加载中：骨架占位 -->
    <div v-if="status === 'loading'" class="mini-map-mask loading">
      <el-icon class="is-loading"><Loading /></el-icon>
      <span>地图加载中...</span>
    </div>

    <!-- 未配置 Key 提示 -->
    <div v-else-if="status === 'no-key'" class="mini-map-mask no-key">
      <el-icon><Warning /></el-icon>
      <span>未配置高德地图 API Key</span>
    </div>

    <!-- 解析失败提示 -->
    <div v-else-if="status === 'failed'" class="mini-map-mask failed">
      <el-icon><LocationInformation /></el-icon>
      <span>位置解析失败</span>
      <el-button type="primary" size="small" plain @click="handleRetry">重新加载</el-button>
    </div>
  </div>
</template>

<style scoped>
.mini-map-wrapper {
  position: relative;
  width: 100%;
  height: 160px;
  border-radius: var(--radius-sm);
  overflow: hidden;
  margin-top: var(--spacing-sm);
  background-color: #f5f7fa;
  border: 1px solid var(--color-border);
}

.mini-map-container {
  width: 100%;
  height: 100%;
}

.mini-map-mask {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  font-size: 12px;
  color: var(--color-text-secondary);
  background-color: rgba(245, 247, 250, 0.92);
}

.mini-map-mask.loading .el-icon {
  font-size: 20px;
  color: var(--color-primary);
  animation: rotating 1.5s linear infinite;
}

.mini-map-mask.no-key {
  color: #e6a23c;
}

.mini-map-mask.no-key .el-icon {
  font-size: 22px;
}

.mini-map-mask.failed {
  color: #909399;
}

.mini-map-mask.failed .el-icon {
  font-size: 22px;
}

@keyframes rotating {
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}
</style>
