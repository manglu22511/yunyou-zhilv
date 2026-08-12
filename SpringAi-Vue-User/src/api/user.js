import request from './request'

/**
 * 获取用户资料接口
 * 
 * @description 获取当前登录用户的详细资料信息
 * @url GET /user/profile
 * 
 * @returns {Promise<Object>} 用户资料数据
 * @returns {string} returns.username - 用户名
 * @returns {string} returns.email - 邮箱
 * @returns {string} returns.nickname - 昵称
 * @returns {string} returns.avatar - 头像URL
 * @returns {string} returns.phone - 手机号
 * @returns {string} returns.gender - 性别（可选值：男、女、保密）
 * @returns {string} returns.birthday - 生日（格式：YYYY-MM-DD）
 * @returns {string} returns.bio - 个人简介
 * @returns {string} returns.createdAt - 账号创建时间
 * @returns {string} returns.lastLoginAt - 最后登录时间
 * 
 * @example
 * // 响应示例
 * {
 *   "username": "testuser",
 *   "email": "test@example.com",
 *   "nickname": "测试用户",
 *   "avatar": "https://example.com/avatar.jpg",
 *   "phone": "13800138000",
 *   "gender": "保密",
 *   "birthday": "1990-01-01",
 *   "bio": "热爱旅行，喜欢探索未知",
 *   "createdAt": "2024-01-01 10:00:00",
 *   "lastLoginAt": "2024-01-09 14:30:00"
 * }
 * 
 * @error 401 未登录或token已过期
 * @error 404 用户不存在
 * @error 500 服务器内部错误
 */
export function getProfile() {
  return request.get('/user/profile')
}

/**
 * 更新用户资料接口
 * 
 * @description 更新当前登录用户的资料信息（部分更新，仅更新传入的字段）
 * @url PUT /user/profile
 * 
 * @param {Object} data - 用户资料更新参数（所有字段均为可选，仅更新传入的字段）
 * @param {string} data.nickname - 昵称
 * @param {string} data.avatar - 头像URL
 * @param {string} data.phone - 手机号
 * @param {string} data.gender - 性别（可选值：男、女、保密）
 * @param {string} data.birthday - 生日（格式：YYYY-MM-DD）
 * @param {string} data.bio - 个人简介
 * 
 * @returns {Promise<Object>} 更新后的用户资料数据（结构同 getProfile 响应）
 * 
 * @example
 * // 请求示例
 * {
 *   "nickname": "旅行达人",
 *   "phone": "13900139000",
 *   "bio": "走遍山川湖海"
 * }
 * 
 * @example
 * // 响应示例
 * {
 *   "username": "testuser",
 *   "email": "test@example.com",
 *   "nickname": "旅行达人",
 *   "avatar": "https://example.com/avatar.jpg",
 *   "phone": "13900139000",
 *   "gender": "保密",
 *   "birthday": "1990-01-01",
 *   "bio": "走遍山川湖海",
 *   "createdAt": "2024-01-01 10:00:00",
 *   "lastLoginAt": "2024-01-09 14:30:00"
 * }
 * 
 * @error 400 参数校验失败（字段格式错误，如手机号格式不正确）
 * @error 401 未登录或token已过期
 * @error 404 用户不存在
 * @error 500 服务器内部错误
 */
export function updateProfile(data) {
  return request.put('/user/profile', data)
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
