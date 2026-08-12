import axios from 'axios'
import { ElMessage } from 'element-plus'
import { useUserStore } from '../stores/user'

/**
 * Axios 请求实例配置
 * 
 * 基础配置：
 * - baseURL: 从环境变量 VITE_API_BASE_URL 读取，默认 '/api'
 * - timeout: 请求超时时间 60000ms（60秒）
 * 
 * 请求拦截器：
 * - 自动从 localStorage 读取 token（键名：travel_token）
 * - 在请求头添加 Authorization: Bearer {token}
 * 
 * 响应拦截器：
 * - 成功响应：直接返回 response.data
 * - 401 错误：清除登录状态，跳转登录页（携带 redirect 参数）
 * - 其他错误：显示后端返回的 msg 或默认错误信息
 * 
 * 注意：AI 相关接口（如 generatePlan）需要更长的超时时间，可在调用时通过 config.timeout 单独设置
 */
const service = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  timeout: 60000,
})

/**
 * 请求拦截器
 * 
 * 功能：
 * 1. 自动注入认证 token 到请求头
 * 2. 从 localStorage 读取键名为 'travel_token' 的 token
 * 3. 设置 Authorization 头为 'Bearer {token}' 格式
 * 
 * @param {Object} config - axios 请求配置对象
 * @returns {Object} 处理后的请求配置
 */
service.interceptors.request.use(
  (config) => {
    const token = localStorage.getItem('travel_token')
    if (token) {
      config.headers.Authorization = `Bearer ${token}`
    }
    return config
  },
  (error) => Promise.reject(error),
)

/**
 * 响应拦截器
 * 
 * 功能：
 * 1. 成功响应：提取并返回 response.data
 * 2. 401 错误处理：
 *    - 清除用户登录状态（token、userInfo）
 *    - 显示"登录已过期"提示
 *    - 跳转至登录页，携带当前页面路径作为 redirect 参数
 * 3. 其他错误处理：
 *    - 优先显示后端返回的 msg 字段
 *    - 其次显示 error.message
 *    - 兜底显示"请求失败"
 * 
 * @param {Object} response - 成功响应对象
 * @param {Object} error - 错误对象
 * @returns {Promise} 处理后的响应数据或错误
 */
service.interceptors.response.use(
  (response) => response.data,
  (error) => {
    const { response } = error
    if (response && response.status === 401) {
      // 登录态失效：清除登录信息并跳转登录页
      const userStore = useUserStore()
      userStore.logout()
      // 优先展示后端返回的提示（如"请重新登录"），兜底"登录已过期"
      const msg = response?.data?.msg || '登录已过期'
      ElMessage.error(msg)
      // 为避免循环依赖，使用 window.location 跳转而非 import router
      // 登录页本身不需要 redirect
      if (!window.location.pathname.startsWith('/login')) {
        const redirect = window.location.pathname + window.location.search
        window.location.href = `/login?redirect=${encodeURIComponent(redirect)}`
      }
    } else if (response?.data instanceof Blob) {
      // 文件导出类接口（responseType=blob）的错误体是 JSON 封装的 Blob，
      // 交给调用方解析出友好提示，这里不弹无意义的英文错误
      return Promise.reject(error)
    } else {
      // 其他错误：优先展示后端 msg，其次 error.message
      const msg = response?.data?.msg || error.message || '请求失败'
      ElMessage.error(msg)
    }
    return Promise.reject(error)
  },
)

export default service
