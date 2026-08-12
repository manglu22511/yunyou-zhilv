import request from './request'

/**
 * 生成旅行规划接口
 * 
 * @description 根据用户输入的旅行偏好和参数，调用AI生成详细的旅行规划方案
 * @url POST /plan/generate
 * 
 * @param {Object} data - 生成规划请求参数
 * @param {string} data.city - 目的地城市名称（必填）
 * @param {string} data.startDate - 开始日期（必填，格式：YYYY-MM-DD）
 * @param {string} data.endDate - 结束日期（必填，格式：YYYY-MM-DD，须晚于startDate）
 * @param {number} data.travelers - 旅行人数（必填，1-10人）
 * @param {string} data.pace - 节奏偏好（必填，可选值：轻松、适中、紧凑）
 * @param {string} data.accommodation - 住宿偏好（必填，可选值：舒适型、高档型、经济型）
 * @param {number} data.budget - 旅行预算（必填，单位：元，>=0）
 * @param {string[]} data.travelPreferences - 旅行偏好多选（可选，可选值：自然风景、拍照、美食、古镇、休闲、小资）
 * @param {string[]} data.foodPreferences - 饮食偏好多选（可选，可选值：少辣、重辣、清淡）
 * @param {string} data.extraRequirements - 额外要求（可选，最多500字符）
 * 
 * @returns {Promise<Object>} 规划结果数据
 * @returns {string} returns.tripTitle - 行程标题
 * @returns {string} returns.planId - 规划ID
 * @returns {string} returns.dateRange - 日期范围（如：2024-01-01 ~ 2024-01-05）
 * @returns {string[]} returns.locations - 旅行地点列表
 * @returns {string} returns.travelTips - 旅行提示
 * @returns {Object} returns.budget - 预算明细
 * @returns {number} returns.budget.tickets - 景点门票总金额
 * @returns {number} returns.budget.hotel - 酒店住宿总金额
 * @returns {number} returns.budget.food - 餐饮总金额
 * @returns {number} returns.budget.transport - 交通总金额
 * @returns {Object[]} returns.dailyExpenses - 按天花费明细
 * @returns {string} returns.dailyExpenses[].date - 日期
 * @returns {number} returns.dailyExpenses[].tickets - 当日门票费用
 * @returns {number} returns.dailyExpenses[].food - 当日餐饮费用
 * @returns {number} returns.dailyExpenses[].transport - 当日交通费用
 * @returns {number} returns.dailyExpenses[].hotel - 当日住宿费用
 * @returns {Object[]} returns.mapPoints - 地图点位信息
 * @returns {string} returns.mapPoints[].date - 日期
 * @returns {Object[]} returns.mapPoints[].attractions - 景点列表
 * @returns {string} returns.mapPoints[].attractions[].theme - 景点主题
 * @returns {string} returns.mapPoints[].attractions[].address - 详细地址
 * @returns {string} returns.mapPoints[].attractions[].intro - 景点简介
 * @returns {Object[]} returns.dailyItinerary - 每日行程
 * @returns {number} returns.dailyItinerary[].day - 第几天
 * @returns {string} returns.dailyItinerary[].title - 当日标题
 * @returns {string} returns.dailyItinerary[].date - 日期
 * @returns {Object[]} returns.dailyItinerary[].attractions - 景点列表
 * @returns {string} returns.dailyItinerary[].attractions[].name - 景点名称
 * @returns {string} returns.dailyItinerary[].attractions[].address - 景点地址
 * @returns {string} returns.dailyItinerary[].food - 餐饮建议
 * @returns {string} returns.dailyItinerary[].accommodation - 住宿安排
 * @returns {string} returns.dailyItinerary[].transport - 交通信息
 * @returns {string} returns.dailyItinerary[].tips - 旅行建议
 * 
 * @example
 * // 请求示例
 * {
 *   "city": "厦门",
 *   "startDate": "2024-01-01",
 *   "endDate": "2024-01-05",
 *   "travelers": 2,
 *   "pace": "适中",
 *   "accommodation": "舒适型",
 *   "budget": 5000,
 *   "travelPreferences": ["自然风景", "美食"],
 *   "foodPreferences": ["清淡"],
 *   "extraRequirements": "希望多安排一些海边活动"
 * }
 * 
 * @example
 * // 响应示例
 * {
 *   "tripTitle": "厦门5日休闲游",
 *   "planId": "plan_20240101_001",
 *   "dateRange": "2024-01-01 ~ 2024-01-05",
 *   "locations": ["厦门"],
 *   "travelTips": "建议携带防晒用品，注意海边安全",
 *   "budget": {
 *     "tickets": 800,
 *     "hotel": 2000,
 *     "food": 1500,
 *     "transport": 700
 *   },
 *   "dailyExpenses": [
 *     {
 *       "date": "2024-01-01",
 *       "tickets": 200,
 *       "food": 300,
 *       "transport": 150,
 *       "hotel": 400
 *     }
 *   ],
 *   "mapPoints": [
 *     {
 *       "date": "2024-01-01",
 *       "attractions": [
 *         {
 *           "theme": "海滨风光",
 *           "address": "厦门市思明区环岛路",
 *           "intro": "厦门著名海滨景点，风景优美"
 *         }
 *       ]
 *     }
 *   ],
 *   "dailyItinerary": [
 *     {
 *       "day": 1,
 *       "title": "初识厦门",
 *       "date": "2024-01-01",
 *       "attractions": [
 *         {
 *           "name": "环岛路",
 *           "address": "厦门市思明区环岛路"
 *         }
 *       ],
 *       "food": "建议在曾厝垵品尝海鲜",
 *       "accommodation": "入住思明区舒适型酒店",
 *       "transport": "机场大巴直达市区",
 *       "tips": "第一天行程轻松，适应环境"
 *     }
 *   ]
 * }
 * 
 * @error 400 参数校验失败（缺少必填字段或格式错误）
 * @error 401 未登录或token已过期
 * @error 500 服务器内部错误或AI生成失败
 */
export function generatePlan(data) {
  return request.post('/plan/generate', data, { timeout: 360000 })
}

/**
 * 获取规划历史记录接口
 * 
 * @description 获取当前用户的所有历史旅行规划记录
 * @url GET /plan/history
 * 
 * @returns {Promise<Object[]>} 规划历史列表
 * @returns {string} returns[].planId - 规划ID
 * @returns {string} returns[].tripTitle - 行程标题
 * @returns {string} returns[].city - 目的地城市
 * @returns {string} returns[].startDate - 开始日期
 * @returns {string} returns[].endDate - 结束日期
 * @returns {number} returns[].travelers - 旅行人数
 * @returns {number} returns[].budget - 预算金额
 * @returns {string} returns[].createdAt - 创建时间
 * 
 * @example
 * // 响应示例
 * [
 *   {
 *     "planId": "plan_20240101_001",
 *     "tripTitle": "厦门5日休闲游",
 *     "city": "厦门",
 *     "startDate": "2024-01-01",
 *     "endDate": "2024-01-05",
 *     "travelers": 2,
 *     "budget": 5000,
 *     "createdAt": "2024-01-01 10:30:00"
 *   }
 * ]
 * 
 * @error 401 未登录或token已过期
 * @error 500 服务器内部错误
 */
export function getPlanHistory() {
  return request.get('/plan/history')
}

/**
 * 获取某次规划的清单接口
 * 
 * @description 获取指定规划ID的旅行清单数据（已废弃，建议使用 getPlanResult）
 * @url GET /plan/checklist/{planId}
 * 
 * @param {string} planId - 规划ID（必填，路径参数）
 * 
 * @returns {Promise<Object[]>} 清单分类列表
 * @returns {string} returns[].category - 分类名称（如：必备物品、衣物、证件等）
 * @returns {Object[]} returns[].items - 清单项列表
 * @returns {number} returns[].items[].id - 清单项ID
 * @returns {string} returns[].items[].text - 清单项内容
 * @returns {boolean} returns[].items[].done - 是否已完成
 * 
 * @example
 * // 响应示例
 * [
 *   {
 *     "category": "必备物品",
 *     "items": [
 *       {
 *         "id": 1,
 *         "text": "身份证",
 *         "done": false
 *       },
 *       {
 *         "id": 2,
 *         "text": "手机充电器",
 *         "done": true
 *       }
 *     ]
 *   }
 * ]
 * 
 * @error 400 规划ID不存在或格式错误
 * @error 401 未登录或token已过期
 * @error 404 规划记录不存在
 * @error 500 服务器内部错误
 */
export function getChecklist(planId) {
  return request.get(`/plan/checklist/${planId}`)
}

/**
 * 获取某次规划的结果接口
 * 
 * @description 获取指定规划ID的详细规划结果数据
 * @url GET /plan/result/{planId}
 * 
 * @param {string} planId - 规划ID（必填，路径参数）
 * 
 * @returns {Promise<Object>} 规划结果数据（结构同 generatePlan 的响应）
 * 
 * @example
 * // 响应示例
 * {
 *   "tripTitle": "厦门5日休闲游",
 *   "planId": "plan_20240101_001",
 *   "dateRange": "2024-01-01 ~ 2024-01-05",
 *   "locations": ["厦门"],
 *   "travelTips": "建议携带防晒用品",
 *   "budget": {
 *     "tickets": 800,
 *     "hotel": 2000,
 *     "food": 1500,
 *     "transport": 700
 *   },
 *   "dailyExpenses": [...],
 *   "mapPoints": [...],
 *   "dailyItinerary": [...]
 * }
 * 
 * @error 400 规划ID不存在或格式错误
 * @error 401 未登录或token已过期
 * @error 404 规划记录不存在
 * @error 500 服务器内部错误
 */
export function getPlanResult(planId) {
  return request.get(`/plan/result/${planId}`)
}

/**
 * 获取最新一次规划的结果接口
 * 
 * @description 获取当前用户最近一次生成的旅行规划结果
 * @url GET /plan/result/latest
 * 
 * @returns {Promise<Object>} 规划结果数据（结构同 generatePlan 的响应）
 * 
 * @example
 * // 响应示例
 * {
 *   "tripTitle": "厦门5日休闲游",
 *   "planId": "plan_20240101_001",
 *   "dateRange": "2024-01-01 ~ 2024-01-05",
 *   "locations": ["厦门"],
 *   "travelTips": "建议携带防晒用品",
 *   "budget": {...},
 *   "dailyExpenses": [...],
 *   "mapPoints": [...],
 *   "dailyItinerary": [...]
 * }
 * 
 * @error 401 未登录或token已过期
 * @error 404 用户没有任何规划记录
 * @error 500 服务器内部错误
 */
export function getLatestPlanResult() {
  return request.get('/plan/result/latest')
}

/**
 * 删除指定规划接口
 * 
 * @description 删除指定的旅行规划记录，仅允许删除自己创建的规划
 * @url DELETE /plan/result/{planId}
 * 
 * @param {string|number} planId - 规划ID（必填，路径参数）
 * 
 * @returns {Promise<void>} 无返回数据
 * 
 * @error 401 未登录或token已过期
 * @error 403 无权删除该规划
 * @error 404 规划记录不存在
 * @error 500 服务器内部错误
 */
export function deletePlan(planId) {
  return request.delete(`/plan/result/${planId}`)
}

/**
 * 导出行程单接口
 * 
 * @description 将指定规划的完整内容导出为 PDF / Markdown 文档，返回文件字节流（Blob）。
 * 文件名由后端生成，格式：行程名称_YYYYMMDD.后缀。
 * @url GET /plan/export/{planId}?format=pdf|md
 * 
 * @param {string|number} planId - 规划ID（必填，路径参数）
 * @param {string} format - 导出格式（必填，可选值：pdf | md）
 * 
 * @returns {Promise<Blob>} 导出的文档文件内容
 * 
 * @error 400 规划ID不存在或格式错误
 * @error 401 未登录或token已过期
 * @error 404 规划记录不存在
 * @error 500 文档生成失败（如中文字体缺失）
 */
export function exportPlan(planId, format = 'pdf') {
  return request.get(`/plan/export/${planId}`, {
    params: { format },
    responseType: 'blob',
    timeout: 120000,
  })
}
