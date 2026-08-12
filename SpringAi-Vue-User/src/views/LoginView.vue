<script setup>
import { reactive, ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { useUserStore } from '../stores/user'
import { getCaptcha, login, register, uploadAvatar } from '../api/auth'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

// 登录表单引用
const formRef = ref(null)
// 密码可见性
const passwordVisible = ref(false)
// 提交中状态
const loading = ref(false)

// 验证码
const captchaId = ref('')
const captchaImg = ref('')

// 登录表单数据
const form = reactive({
  username: '',
  password: '',
  captcha: '',
  remember: false,
})

// 登录校验规则
const rules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 20, message: '密码长度为 6-20 位', trigger: 'blur' },
  ],
  captcha: [
    { required: true, message: '请输入验证码', trigger: 'blur' },
  ],
}

// 获取验证码
const fetchCaptcha = async () => {
  try {
    const res = await getCaptcha()
    // res = { code, msg, data: { captchaId, img } }
    const data = res && res.data ? res.data : res
    captchaId.value = data.captchaId
    captchaImg.value = data.img
    form.captcha = ''
  } catch {
    // 错误已由拦截器统一提示
  }
}

// 点击验证码图片刷新
const handleRefreshCaptcha = () => {
  fetchCaptcha()
}

// 登录提交
const handleLogin = async () => {
  if (!formRef.value) return
  try {
    await formRef.value.validate()
  } catch {
    return
  }

  loading.value = true
  try {
    const res = await login({
      username: form.username,
      password: form.password,
      captcha: form.captcha,
      captchaId: captchaId.value,
    })

    // res = { code, msg, data: { token, userInfo } }
    const payload = res && res.data && (res.data.token || res.data.userInfo)
      ? res.data
      : res

    const { token, userInfo } = payload || {}

    if (!token) {
      ElMessage.error('登录失败，请稍后重试')
      loading.value = false
      // 刷新验证码
      fetchCaptcha()
      return
    }

    userStore.login({ token, userInfo })

    const redirect = route.query.redirect
    router.replace(typeof redirect === 'string' && redirect ? redirect : '/plan')
  } catch {
    loading.value = false
    // 登录失败刷新验证码
    fetchCaptcha()
  }
}

// ============ 注册弹窗 ============
const registerVisible = ref(false)
const registerFormRef = ref(null)
const registerLoading = ref(false)
// 头像上传中
const avatarUploading = ref(false)
// 头像预览 URL（已上传返回的 URL）
const avatarUrl = ref('')

const registerForm = reactive({
  username: '',
  nickname: '',
  email: '',
  avatar: '',
  password: '',
  confirmPassword: '',
})

// 注册表单校验：确认密码一致性
const validateConfirmPassword = (rule, value, callback) => {
  if (value !== registerForm.password) {
    callback(new Error('两次输入的密码不一致'))
  } else {
    callback()
  }
}

const registerRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { min: 3, max: 20, message: '用户名长度为 3-20 位', trigger: 'blur' },
  ],
  nickname: [
    { required: true, message: '请输入账号昵称', trigger: 'blur' },
  ],
  email: [
    { required: true, message: '请输入电子邮箱', trigger: 'blur' },
    { type: 'email', message: '邮箱格式不正确', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 20, message: '密码长度为 6-20 位', trigger: 'blur' },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入密码', trigger: 'blur' },
    { validator: validateConfirmPassword, trigger: 'blur' },
  ],
}

// 打开注册弹窗
const handleOpenRegister = () => {
  registerVisible.value = true
  // 重置表单
  Object.assign(registerForm, {
    username: '',
    nickname: '',
    email: '',
    avatar: '',
    password: '',
    confirmPassword: '',
  })
  avatarUrl.value = ''
  // 等待弹窗渲染后清除校验状态
  setTimeout(() => {
    registerFormRef.value?.clearValidate()
  }, 0)
}

// 头像上传：先调用上传接口获取 URL，存入表单
// before-upload 钩子接收的是原始文件本身（UploadRawFile），可直接使用
const handleAvatarChange = async (file) => {
  // 限制文件类型与大小
  const isImage = ['image/jpeg', 'image/png', 'image/gif', 'image/webp'].includes(file.type)
  if (!isImage) {
    ElMessage.error('头像仅支持 JPG/PNG/GIF/WEBP 格式')
    return false
  }
  const isLt2M = file.size / 1024 / 1024 < 2
  if (!isLt2M) {
    ElMessage.error('头像大小不能超过 2MB')
    return false
  }

  avatarUploading.value = true
  try {
    const res = await uploadAvatar(file)
    const url = res && res.data ? res.data : res
    avatarUrl.value = url
    registerForm.avatar = url
  } catch {
    // 错误已由拦截器统一提示
  } finally {
    avatarUploading.value = false
  }
  // 返回 false 阻止 Element Plus 默认上传行为
  return false
}

// 注册提交
const handleRegister = async () => {
  if (!registerFormRef.value) return
  try {
    await registerFormRef.value.validate()
  } catch {
    return
  }

  registerLoading.value = true
  try {
    await register({
      username: registerForm.username,
      nickname: registerForm.nickname,
      email: registerForm.email,
      avatar: registerForm.avatar,
      password: registerForm.password,
    })
    ElMessage.success('注册成功，请登录')
    registerVisible.value = false
    // 将用户名回填到登录表单
    form.username = registerForm.username
    form.password = ''
    // 刷新验证码
    fetchCaptcha()
  } catch {
    // 错误已由拦截器统一提示
  } finally {
    registerLoading.value = false
  }
}

// 页面加载时获取验证码
onMounted(() => {
  fetchCaptcha()
})
</script>

<template>
  <div class="login-page">
    <div class="login-card">
      <h1 class="login-title">智能旅行助手</h1>
      <p class="login-subtitle">欢迎回来，请登录您的账号</p>

      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
        size="large"
        @keyup.enter="handleLogin"
      >
        <el-form-item label="用户名" prop="username">
          <el-input
            v-model="form.username"
            placeholder="请输入用户名"
            :prefix-icon="'User'"
            clearable
          />
        </el-form-item>

        <el-form-item label="密码" prop="password">
          <el-input
            v-model="form.password"
            :type="passwordVisible ? 'text' : 'password'"
            placeholder="请输入密码"
            :prefix-icon="'Lock'"
          >
            <template #suffix>
              <el-icon class="password-toggle" @click="passwordVisible = !passwordVisible">
                <component :is="passwordVisible ? 'View' : 'Hide'" />
              </el-icon>
            </template>
          </el-input>
        </el-form-item>

        <el-form-item label="验证码" prop="captcha">
          <div class="captcha-row">
            <el-input
              v-model="form.captcha"
              placeholder="请输入验证码"
              :prefix-icon="'Key'"
              clearable
              class="captcha-input"
            />
            <div class="captcha-img" @click="handleRefreshCaptcha" title="点击刷新验证码">
              <img
                v-if="captchaImg"
                :src="'data:image/png;base64,' + captchaImg"
                alt="验证码"
              />
              <span v-else class="captcha-loading">加载中...</span>
            </div>
          </div>
        </el-form-item>

        <div class="login-options">
          <el-checkbox v-model="form.remember">记住我</el-checkbox>
          <a class="register-link" href="javascript:;" @click="handleOpenRegister">注册新账号</a>
        </div>

        <el-button
          type="primary"
          class="login-button"
          :loading="loading"
          @click="handleLogin"
        >
          登录
        </el-button>
      </el-form>
    </div>

    <!-- 注册弹窗 -->
    <el-dialog
      v-model="registerVisible"
      title="注册新账号"
      width="460px"
      align-center
      :close-on-click-modal="false"
    >
      <el-form
        ref="registerFormRef"
        :model="registerForm"
        :rules="registerRules"
        label-position="top"
      >
        <!-- 头像上传 -->
        <el-form-item label="头像" class="avatar-form-item">
          <el-upload
            class="avatar-uploader"
            :show-file-list="false"
            :before-upload="handleAvatarChange"
            accept="image/jpeg,image/png,image/gif,image/webp"
          >
            <div v-if="avatarUrl" class="avatar-preview">
              <img :src="avatarUrl" alt="头像" />
            </div>
            <div v-else class="avatar-placeholder" v-loading="avatarUploading">
              <el-icon class="avatar-icon"><Plus /></el-icon>
              <span>点击上传</span>
            </div>
          </el-upload>
        </el-form-item>

        <el-form-item label="用户名" prop="username">
          <el-input v-model="registerForm.username" placeholder="请输入用户名（登录标识）" clearable />
        </el-form-item>

        <el-form-item label="账号昵称" prop="nickname">
          <el-input v-model="registerForm.nickname" placeholder="请输入账号昵称" clearable />
        </el-form-item>

        <el-form-item label="电子邮箱" prop="email">
          <el-input v-model="registerForm.email" placeholder="请输入电子邮箱" clearable />
        </el-form-item>

        <el-form-item label="密码" prop="password">
          <el-input
            v-model="registerForm.password"
            type="password"
            placeholder="请输入密码（6-20位）"
            show-password
            clearable
          />
        </el-form-item>

        <el-form-item label="确认密码" prop="confirmPassword">
          <el-input
            v-model="registerForm.confirmPassword"
            type="password"
            placeholder="请再次输入密码"
            show-password
            clearable
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="registerVisible = false">取消</el-button>
        <el-button type="primary" :loading="registerLoading" @click="handleRegister">
          注册
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: var(--spacing-md);
  background: linear-gradient(135deg, #e0eaff, #f5f7fa);
}

.login-card {
  width: 400px;
  max-width: 100%;
  background: var(--color-bg-card);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-md);
  padding: var(--spacing-xl);
  box-sizing: border-box;
}

.login-title {
  margin: 0;
  text-align: center;
  font-size: 24px;
  font-weight: 600;
  color: var(--color-primary);
  line-height: 1.4;
}

.login-subtitle {
  margin: var(--spacing-sm) 0 32px;
  text-align: center;
  font-size: 14px;
  color: var(--color-text-secondary);
}

/* 验证码行：输入框 + 图片并排 */
.captcha-row {
  display: flex;
  gap: var(--spacing-sm);
  width: 100%;
  align-items: center;
}

.captcha-input {
  flex: 1;
}

.captcha-img {
  flex-shrink: 0;
  width: 130px;
  height: 44px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #fff;
  transition: border-color 0.2s ease;
}

.captcha-img:hover {
  border-color: var(--color-primary);
}

.captcha-img img {
  max-width: 100%;
  max-height: 100%;
  object-fit: contain;
}

.captcha-loading {
  font-size: 12px;
  color: var(--color-text-secondary);
}

.login-options {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: var(--spacing-md);
}

.register-link {
  font-size: 14px;
  color: var(--color-primary);
  text-decoration: none;
}

.register-link:hover {
  color: var(--color-primary-light);
}

.password-toggle {
  cursor: pointer;
  color: var(--color-text-secondary);
}

.password-toggle:hover {
  color: var(--color-primary);
}

.login-button {
  width: 100%;
  margin-top: var(--spacing-sm);
  height: 44px;
  font-size: 16px;
}

/* ============ 注册弹窗：头像上传 ============ */
.avatar-form-item {
  text-align: center;
}

.avatar-uploader {
  display: inline-block;
}

.avatar-placeholder,
.avatar-preview {
  width: 100px;
  height: 100px;
  border-radius: 50%;
  border: 1px dashed var(--color-border);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  overflow: hidden;
  transition: border-color 0.2s ease;
}

.avatar-placeholder:hover {
  border-color: var(--color-primary);
  color: var(--color-primary);
}

.avatar-icon {
  font-size: 24px;
  margin-bottom: 4px;
}

.avatar-placeholder span {
  font-size: 12px;
  color: var(--color-text-secondary);
}

.avatar-preview img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

/* 移动端响应式 */
@media (max-width: 480px) {
  .login-card {
    width: 100%;
    padding: var(--spacing-lg);
    border-radius: var(--radius-md);
  }

  .login-subtitle {
    margin-bottom: var(--spacing-lg);
  }

  .captcha-img {
    width: 120px;
    height: 40px;
  }
}
</style>
