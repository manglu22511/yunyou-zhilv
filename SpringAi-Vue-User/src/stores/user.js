import { ref, computed } from 'vue'
import { defineStore } from 'pinia'

// localStorage 存储键
const TOKEN_KEY = 'travel_token'
const USER_KEY = 'travel_user'

/**
 * 用户状态 store（setup store 风格）
 * 管理 token 与用户信息，并持久化至 localStorage
 */
export const useUserStore = defineStore('user', () => {
  // 从 localStorage 读取初始 token
  const token = ref(localStorage.getItem(TOKEN_KEY) || '')

  // 从 localStorage 读取并解析用户信息
  const readUserInfo = () => {
    try {
      const raw = localStorage.getItem(USER_KEY)
      return raw ? JSON.parse(raw) : null
    } catch {
      return null
    }
  }
  const userInfo = ref(readUserInfo())

  // 是否已登录（token 非空）
  const isLoggedIn = computed(() => !!token.value)

  // 设置 token，并同步至 localStorage
  function setToken(newToken) {
    token.value = newToken || ''
    if (newToken) {
      localStorage.setItem(TOKEN_KEY, newToken)
    } else {
      localStorage.removeItem(TOKEN_KEY)
    }
  }

  // 设置用户信息，并同步至 localStorage
  function setUserInfo(info) {
    userInfo.value = info || null
    if (info) {
      localStorage.setItem(USER_KEY, JSON.stringify(info))
    } else {
      localStorage.removeItem(USER_KEY)
    }
  }

  // 登录：同时写入 token 与用户信息
  function login({ token: newToken, userInfo: info }) {
    setToken(newToken)
    setUserInfo(info)
  }

  // 登出：清除 state 与 localStorage
  function logout() {
    token.value = ''
    userInfo.value = null
    localStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem(USER_KEY)
  }

  return {
    token,
    userInfo,
    isLoggedIn,
    setToken,
    setUserInfo,
    login,
    logout,
  }
})
