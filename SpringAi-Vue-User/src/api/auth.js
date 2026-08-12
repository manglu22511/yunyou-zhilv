import request from './request'

/**
 * 获取验证码
 * 后端生成图片验证码存入 Redis（60s 过期），返回 captchaId + base64 图片
 *
 * @returns {Promise<Object>} { captchaId, img }
 */
export function getCaptcha() {
  return request.get('/auth/captcha')
}

/**
 * 用户登录接口
 *
 * @param {Object} data - 登录请求参数
 * @param {string} data.username - 用户名
 * @param {string} data.password - 密码（6-20位）
 * @param {string} data.captcha - 验证码
 * @param {string} data.captchaId - 验证码标识
 *
 * @returns {Promise<Object>} { code, msg, data: { token, userInfo } }
 */
export function login(data) {
  return request.post('/auth/login', data)
}

/**
 * 用户注册接口
 *
 * @param {Object} data - 注册请求参数
 * @param {string} data.username - 用户名（唯一）
 * @param {string} data.nickname - 账号昵称
 * @param {string} data.email - 电子邮箱
 * @param {string} data.avatar - 头像URL（由上传接口返回）
 * @param {string} data.password - 密码（6-20位）
 *
 * @returns {Promise<Object>} { code, msg, data }
 */
export function register(data) {
  return request.post('/auth/register', data)
}

/**
 * 头像上传接口
 * 将头像文件上传到 Minio，返回可访问的 URL
 *
 * @param {File} file - 头像文件
 * @returns {Promise<Object>} { code, msg, data: url }
 */
export function uploadAvatar(file) {
  const formData = new FormData()
  formData.append('file', file)
  return request.post('/user/upload/avatar', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
  })
}
