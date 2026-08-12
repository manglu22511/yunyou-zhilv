import { createRouter, createWebHistory } from 'vue-router'
import { useUserStore } from '../stores/user'

const routes = [
  {
    path: '/login',
    name: 'login',
    // 懒加载登录页（无布局）
    component: () => import('../views/LoginView.vue'),
  },
  {
    path: '/',
    // 主布局作为父级，根路径重定向至 /plan
    component: () => import('../views/MainLayout.vue'),
    redirect: '/plan',
    children: [
      {
        path: 'plan',
        name: 'plan',
        component: () => import('../views/PlanView.vue'),
        meta: { title: '规划' },
      },
      {
        path: 'checklist',
        name: 'checklist',
        component: () => import('../views/ChecklistView.vue'),
        meta: { title: '规划结果' },
      },
      {
        path: 'chat',
        name: 'chat',
        component: () => import('../views/ChatView.vue'),
        meta: { title: '和Ai对话' },
      },
      {
        path: 'user',
        name: 'user',
        component: () => import('../views/UserCenterView.vue'),
        meta: { title: '用户中心' },
      },
    ],
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

// 全局前置守卫：鉴权
router.beforeEach((to, from, next) => {
  const userStore = useUserStore()

  if (to.path === '/login') {
    // 已登录访问登录页，重定向至 /plan
    if (userStore.isLoggedIn) {
      next('/plan')
    } else {
      next()
    }
  } else {
    // 受保护路由：未登录则跳转登录页并携带 redirect
    if (!userStore.isLoggedIn) {
      next(`/login?redirect=${encodeURIComponent(to.fullPath)}`)
    } else {
      next()
    }
  }
})

export default router
