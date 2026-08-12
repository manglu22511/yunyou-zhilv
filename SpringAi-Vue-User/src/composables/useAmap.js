/**
 * 高德地图（AMap）JS API 集成 composable
 *
 * <p>设计要点：
 * <ul>
 *   <li><b>懒加载</b>：通过动态注入 script 标签按需加载 AMap JS API v2.0，避免首屏 bundle 膨胀</li>
 *   <li><b>单例缓存</b>：使用模块级 Promise 缓存，重复调用共享同一个加载过程</li>
 *   <li><b>插件就绪保证</b>：脚本加载后通过 AMap.plugin() 确保 Geocoder、ToolBar 插件就绪</li>
 *   <li><b>无依赖</b>：不依赖 @amap/amap-jsapi-loader 包，直接使用 script 标签方案</li>
 *   <li><b>优雅降级</b>：未配置 Key 时返回 null 并 console.warn，调用方需自行处理</li>
 * </ul>
 *
 * <p>使用方式：
 * <pre>
 *   import { useAmap, geocode } from '@/composables/useAmap'
 *   const amap = await useAmap()
 *   if (amap) {
 *     const map = new amap.Map(container, { ... })
 *   }
 *   const loc = await geocode('厦门市思明区鼓浪屿')
 * </pre>
 */

const AMapLoader = (() => {
  let loadingPromise = null
  // 脚本加载失败后的最大重试次数
  const MAX_SCRIPT_RETRIES = 3
  let scriptRetryCount = 0

  /**
   * 加载 AMap JS API 并等待必需插件就绪
   *
   * @returns {Promise<any>} window.AMap 命名空间对象；加载失败或未配置 Key 时返回 null
   */
  function load() {
    if (typeof window !== 'undefined' && window.AMap) {
      return ensurePlugins(window.AMap)
    }

    if (loadingPromise) return loadingPromise

    const key = import.meta.env.VITE_AMAP_KEY
    if (!key) {
      console.warn(
        '[useAmap] 未配置 VITE_AMAP_KEY，无法加载高德地图。请在 .env.development 中配置后重启 dev server。',
      )
      return Promise.resolve(null)
    }

    // 高德 JS API v2.0 强制要求安全密钥（securityJsCode）
    // 两种方式都设置，确保校验通过：全局配置 + URL jscode 参数
    const securityCode = import.meta.env.VITE_AMAP_SECURITY_CODE || ''
    if (securityCode) {
      window._AMapSecurityConfig = {
        securityJsCode: securityCode,
      }
    }

    loadingPromise = new Promise((resolve, reject) => {
      const script = document.createElement('script')
      const jscodeParam = securityCode ? `&jscode=${encodeURIComponent(securityCode)}` : ''
      script.src = `https://webapi.amap.com/maps?v=2.0&key=${encodeURIComponent(
        key,
      )}&plugin=AMap.Geocoder,AMap.ToolBar${jscodeParam}`
      script.async = true
      script.onload = () => {
        if (window.AMap) {
          resolve(window.AMap)
        } else {
          reject(new Error('AMap script loaded but window.AMap is undefined'))
        }
      }
      script.onerror = () => {
        // 网络异常时自动重试，避免一次抖动导致地图永久加载失败
        if (scriptRetryCount < MAX_SCRIPT_RETRIES) {
          scriptRetryCount++
          loadingPromise = null
          console.warn(`[useAmap] 脚本加载失败，第 ${scriptRetryCount} 次重试...`)
          const retryDelay = 500 * scriptRetryCount // 递增退避
          setTimeout(() => {
            script.remove()
            load().then(resolve).catch(reject)
          }, retryDelay)
        } else {
          scriptRetryCount = 0
          loadingPromise = null
          reject(new Error('Failed to load AMap script after retries'))
        }
      }
      document.head.appendChild(script)
    })
      .then((AMap) => ensurePlugins(AMap))
      .catch((err) => {
        console.error('[useAmap] AMap 加载失败：', err)
        loadingPromise = null
        return null
      })

    return loadingPromise
  }

  /**
   * 确保 AMap 必需插件（Geocoder、ToolBar）已加载就绪
   * 使用 AMap.plugin() 显式等待插件加载完成，避免脚本 onload 时插件尚未就绪的问题
   * 内置 8 秒超时保护，防止插件加载异常导致 Promise 永久挂起
   */
  function ensurePlugins(AMap) {
    if (!AMap) return Promise.resolve(null)

    return new Promise((resolve) => {
      const requiredPlugins = ['AMap.Geocoder', 'AMap.ToolBar']
      const missing = requiredPlugins.filter((p) => !AMap[p])

      if (missing.length === 0) {
        resolve(AMap)
        return
      }

      const timer = setTimeout(() => {
        console.warn('[useAmap] 插件加载超时，尝试直接使用（可能缺少：', missing.join(', '), ')')
        resolve(AMap)
      }, 8000)

      try {
        AMap.plugin(missing, () => {
          clearTimeout(timer)
          resolve(AMap)
        })
      } catch (e) {
        clearTimeout(timer)
        console.warn('[useAmap] AMap.plugin 调用失败，尝试直接使用：', e)
        resolve(AMap)
      }
    })
  }

  return { load }
})()

/**
 * 获取 AMap 命名空间（懒加载）
 *
 * @returns {Promise&lt;any&gt;} window.AMap；未配置 Key 或加载失败时返回 null
 */
export function useAmap() {
  return AMapLoader.load()
}

/**
 * 将地址文本转换为经纬度（地理编码 / Geocoding）
 *
 * <p>使用 AMap Geocoder 插件，适用于国内地址解析。
 * <p>同一地址在多次调用时使用内部缓存避免重复请求（AMap Geocoder 有 QPS 限制）。
 * <p>内置 10 秒超时保护，防止网络异常导致 Promise 永久挂起。
 * <p>并发控制：高德 Geocoder 对单 key 有 QPS 限制，批量解析时必须限流，
 *    否则并发请求会触发限流导致部分地址解析失败（表现为此起彼伏的加载失败）。
 * <p>失败重试：网络抖动 / 临时限流会自动重试，指数退避。
 *
 * @param {string} address - 待解析的地址，例如 "厦门市思明区鼓浪屿"
 * @param {string} [city] - 可选，限定城市，例如 "厦门"；不传时使用 '全国'
 * @returns {Promise<{lng:number, lat:number, address:string, name?:string} | null>}
 *          解析成功返回坐标对象，失败或超时时返回 null
 */
const geocodeCache = new Map()
const GEOCODE_TIMEOUT = 10000 // 10 秒超时
const GEOCODE_MAX_RETRIES = 2 // 失败后最多重试次数
const GEOCODE_RETRY_DELAY = 600 // 重试基础延迟（毫秒），指数退避
const MAX_CONCURRENT_GEOCODE = 3 // 同时进行的地理编码请求上限

// 简易信号量：限制 geocode 并发数，防止触发高德 QPS 限流
class Semaphore {
  constructor(max) {
    this.max = max
    this.active = 0
    this.waiters = []
  }

  async acquire() {
    if (this.active < this.max) {
      this.active++
      return
    }
    await new Promise((resolve) => this.waiters.push(resolve))
    this.active++
  }

  release() {
    this.active--
    const next = this.waiters.shift()
    if (next) next()
  }
}

const geocodeSemaphore = new Semaphore(MAX_CONCURRENT_GEOCODE)

// 单次解析（带超时），不缓存、不重试
function requestGeocode(AMap, address, city) {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => {
      reject(new Error(`地理编码超时 (${GEOCODE_TIMEOUT / 1000}s): ${address}`))
    }, GEOCODE_TIMEOUT)

    try {
      const geocoder = new AMap.Geocoder({ city: city || '全国' })
      geocoder.getLocation(address, (status, result) => {
        clearTimeout(timer)
        if (status === 'complete' && result?.geocodes?.length) {
          const loc = result.geocodes[0].location
          const out = {
            lng: loc.lng,
            lat: loc.lat,
            address,
            name: result.geocodes[0].name,
          }
          resolve(out)
        } else {
          console.warn('[geocode] 解析失败：', address, status, result)
          resolve(null)
        }
      })
    } catch (e) {
      clearTimeout(timer)
      reject(e)
    }
  })
}

export async function geocode(address, city) {
  if (!address || typeof address !== 'string') {
    return null
  }

  const cacheKey = `${city || ''}|${address}`
  if (geocodeCache.has(cacheKey)) {
    return geocodeCache.get(cacheKey)
  }

  const AMap = await useAmap()
  if (!AMap || !AMap.Geocoder) {
    return null
  }

  // 进入信号量：串行化 / 限流并发，避免 QPS 超限
  await geocodeSemaphore.acquire()
  try {
    let lastResult = null
    for (let attempt = 0; attempt <= GEOCODE_MAX_RETRIES; attempt++) {
      if (attempt > 0) {
        // 指数退避：600ms -> 1200ms
        await new Promise((r) => setTimeout(r, GEOCODE_RETRY_DELAY * attempt))
      }
      try {
        const location = await requestGeocode(AMap, address, city)
        if (location) {
          geocodeCache.set(cacheKey, location)
          return location
        }
        lastResult = null
        if (attempt < GEOCODE_MAX_RETRIES) {
          console.warn(`[geocode] 第 ${attempt + 1} 次解析无结果，准备重试：`, address)
        }
      } catch (err) {
        lastResult = null
        console.error(`[geocode] 第 ${attempt + 1} 次请求异常：`, err.message || err)
      }
    }
    // 全部重试失败：缓存 null，避免同一地址在会话内反复请求
    geocodeCache.set(cacheKey, null)
    return lastResult
  } finally {
    geocodeSemaphore.release()
  }
}

/**
 * 批量地理编码（受并发控制的串行批处理，避免 QPS 限流）
 *
 * <p>与 geocode 相比，这里按顺序逐个解析（依赖信号量限流），
 *    防止景点数量多时一次性并发全部请求导致高德接口限流。
 *    返回结果顺序与 items 一致。
 *
 * @param {Array&lt;{address:string, city?:string, [key:string]:any}&gt;} items - 待解析项
 * @returns {Promise&lt;Array&lt;{item:any, location:object|null}&gt;&gt;}
 */
export async function geocodeBatch(items) {
  if (!Array.isArray(items) || items.length === 0) return []
  const results = []
  // 串行逐个解析（信号量内层已限流，外层再串行一层双保险，避免触发 QPS 限制）
  for (const item of items) {
    const location = await geocode(item.address, item.city)
    results.push({ item, location })
  }
  return results
}

/**
 * 判断一个值是否为有效坐标（数字或数字字符串）
 *
 * <p>后端地理编码回填的 lat/lng 为 JSON 数字，旧数据可能缺失（undefined/null/''），
 * 此函数统一判断，供地图组件决定是直接用坐标初始化还是回退到 geocode。
 *
 * @param {*} v 待判断的值
 * @returns {boolean} true 表示可当作有效坐标数字使用
 */
export function isCoord(v) {
  if (v === null || v === undefined || v === '') return false
  const n = Number(v)
  return !Number.isNaN(n) && Number.isFinite(n)
}
