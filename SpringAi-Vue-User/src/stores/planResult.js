import { ref, computed } from 'vue'
import { defineStore } from 'pinia'
import { getPlanResult, getLatestPlanResult, generatePlan } from '../api/plan'

// 缓存有效期：10 分钟
const CACHE_TTL = 10 * 60 * 1000

// 模拟示例数据（用于前端展示参考）
const MOCK_PLAN_RESULT = {
  tripTitle: '厦门5日海滨休闲之旅',
  planId: 'testuser_xiamen_20240101',
  dateRange: '2024-01-01 ~ 2024-01-05',
  locations: ['厦门', '鼓浪屿', '曾厝垵'],
  travelTips: '1. 建议携带防晒用品和泳衣；2. 鼓浪屿需提前预约船票；3. 品尝当地特色小吃如沙茶面、海蛎煎；4. 注意海边安全，遵守景区规定。',
  budget: {
    tickets: 850,
    hotel: 2400,
    food: 1800,
    transport: 650
  },
  dailyExpenses: [
    { date: '2024-01-01', tickets: 100, food: 280, transport: 150, hotel: 480 },
    { date: '2024-01-02', tickets: 200, food: 350, transport: 80, hotel: 480 },
    { date: '2024-01-03', tickets: 150, food: 320, transport: 100, hotel: 480 },
    { date: '2024-01-04', tickets: 250, food: 380, transport: 120, hotel: 480 },
    { date: '2024-01-05', tickets: 150, food: 470, transport: 200, hotel: 480 }
  ],
  mapPoints: [
    {
      date: '2024-01-01',
      attractions: [
        { theme: '老厦门记忆', name: '白城沙滩', address: '厦门市思明区环岛路白城沙滩', intro: '厦门最美的海滨路段，适合散步骑行，欣赏日出日落' },
        { theme: '老厦门记忆', name: '曾厝垵', address: '厦门市思明区曾厝垵', intro: '充满闽南风情的小渔村，民宿、咖啡馆、小吃云集' }
      ]
    },
    {
      date: '2024-01-02',
      attractions: [
        { theme: '世界遗产', name: '鼓浪屿', address: '厦门市思明区鼓浪屿', intro: '钢琴之岛，万国建筑博览，漫步小巷感受文艺气息' },
        { theme: '古典园林', name: '菽庄花园', address: '厦门市思明区鼓浪屿港仔后路7号', intro: '建于1913年的私家园林，融合中西风格，海景绝佳' }
      ]
    },
    {
      date: '2024-01-03',
      attractions: [
        { theme: '佛教圣地', name: '南普陀寺', address: '厦门市思明区思明南路515号', intro: '千年古刹，香火鼎盛，可俯瞰厦大校园与海景' },
        { theme: '最美校园', name: '厦门大学', address: '厦门市思明区思明南路422号', intro: '中国最美大学之一，芙蓉湖、涂鸦隧道别具特色' }
      ]
    },
    {
      date: '2024-01-04',
      attractions: [
        { theme: '植物王国', name: '万石植物园', address: '厦门市思明区虎园路25号', intro: '热带雨林区、沙生植物区，网红拍照打卡地' },
        { theme: '地道美食', name: '中山路步行街', address: '厦门市思明区中山路', intro: '百年老街，汇聚沙茶面、海蛎煎、花生汤等闽南小吃' }
      ]
    },
    {
      date: '2024-01-05',
      attractions: [
        { theme: '集美学村', name: '集美学村', address: '厦门市集美区集美学村', intro: '陈嘉庚创办的教育圣地，嘉庚建筑风格独特' },
        { theme: '归程', name: '高崎国际机场', address: '厦门市湖里区高崎国际机场', intro: '结束愉快的厦门之旅，期待下次再会' }
      ]
    }
  ],
  dailyItinerary: [
    {
      day: 1,
      title: '初识鹭岛',
      date: '2024-01-01',
      attractions: [
        { name: '环岛路白城沙滩', address: '厦门市思明区环岛路白城沙滩' },
        { name: '曾厝垵文创村', address: '厦门市思明区曾厝垵' }
      ],
      restaurants: [
        {
          name: '曾厝垵海鲜大排档',
          address: '厦门市思明区曾厝垵文创路38号',
          avgPrice: '80元/人',
          recommend: '清蒸石斑鱼、白灼虾'
        },
        {
          name: '老字号沙茶面',
          address: '厦门市思明区曾厝垵社215号',
          avgPrice: '25元/人',
          recommend: '沙茶面、海蛎煎'
        }
      ],
      food: '午餐推荐曾厝垵海鲜大排档，品尝新鲜海鲜；晚餐可在曾厝垵小吃街尝试沙茶面、海蛎煎',
      accommodation: '厦门市思明区环岛南路海景度假酒店',
      hotelName: '环岛南路海景度假酒店',
      hotelAddress: '厦门市思明区环岛南路海景度假酒店',
      transportSegments: [
        {
          origin: '环岛南路海景度假酒店',
          destination: '环岛路白城沙滩',
          mode: '公共交通',
          details: '公交约25分钟，全程约6.2公里。换乘：步行200米 → 乘坐29路 5站 至曾厝垵 → 步行150米',
          duration: '约25分钟',
          cost: '2元',
          notice: '建议预留充足时间，高峰时段注意拥堵'
        },
        {
          origin: '环岛路白城沙滩',
          destination: '曾厝垵文创村',
          mode: '步行',
          details: '步行约1.2公里，约15分钟',
          duration: '约15分钟',
          cost: '0元',
          notice: '两景点距离较近，步行可达'
        },
        {
          origin: '曾厝垵文创村',
          destination: '环岛南路海景度假酒店',
          mode: '公共交通',
          details: '公交约18分钟，全程约4.5公里。换乘：步行100米 → 乘坐29路 4站 至白城 → 步行120米',
          duration: '约18分钟',
          cost: '2元',
          notice: '建议预留充足时间，高峰时段注意拥堵'
        }
      ],
      transport: '【当日交通】酒店→沙滩：公交约25分钟...；沙滩→文创村：步行约15分钟；文创村→酒店：公交约18分钟。',
      tips: '第一天行程轻松，建议傍晚去环岛路看日落，感受厦门慢生活'
    },
    {
      day: 2,
      title: '鼓浪屿漫游',
      date: '2024-01-02',
      attractions: [
        { name: '鼓浪屿码头', address: '厦门市思明区厦门轮渡码头' },
        { name: '菽庄花园', address: '鼓浪屿港仔后路7号' },
        { name: '钢琴博物馆', address: '鼓浪屿菽庄花园内' }
      ],
      restaurants: [
        {
          name: '叶氏麻糍',
          address: '厦门市思明区鼓浪屿龙头路145号',
          avgPrice: '15元/人',
          recommend: '麻糍、花生汤'
        },
        {
          name: '龙头路海鲜餐厅',
          address: '厦门市思明区鼓浪屿龙头路89号',
          avgPrice: '90元/人',
          recommend: '姜母鸭、海蛎煎'
        }
      ],
      food: '午餐在鼓浪屿龙头路品尝叶氏麻糍、黄胜记肉干；晚餐回厦门岛吃地道闽南菜',
      accommodation: '厦门市思明区环岛南路海景度假酒店',
      hotelName: '环岛南路海景度假酒店',
      hotelAddress: '厦门市思明区环岛南路海景度假酒店',
      transportSegments: [
        {
          origin: '环岛南路海景度假酒店',
          destination: '鼓浪屿码头',
          mode: '公共交通',
          details: '公交约30分钟，全程约8公里。换乘：步行300米 → 乘坐87路 6站 至轮渡码头 → 乘船前往鼓浪屿（船票35元）',
          duration: '约45分钟',
          cost: '2元+船票35元',
          notice: '轮渡船票建议提前一天预约'
        },
        {
          origin: '鼓浪屿码头',
          destination: '菽庄花园',
          mode: '步行',
          details: '步行约1.5公里，约20分钟',
          duration: '约20分钟',
          cost: '0元',
          notice: '两景点距离较近，步行可达'
        },
        {
          origin: '菽庄花园',
          destination: '钢琴博物馆',
          mode: '步行',
          details: '步行约500米，约7分钟',
          duration: '约7分钟',
          cost: '0元',
          notice: '两景点距离较近，步行可达'
        },
        {
          origin: '钢琴博物馆',
          destination: '环岛南路海景度假酒店',
          mode: '公共交通',
          details: '乘船返回厦门岛 → 公交约25分钟返回酒店',
          duration: '约45分钟',
          cost: '2元+船票35元',
          notice: '末班船约22点，注意返程时间'
        }
      ],
      transport: '【当日交通】酒店→轮渡码头：公交+轮渡...；岛上各景点步行游览。',
      tips: '鼓浪屿建议步行游览，穿舒适鞋子；岛上小巷众多，可随意探索'
    },
    {
      day: 3,
      title: '学府禅韵',
      date: '2024-01-03',
      attractions: [
        { name: '南普陀寺', address: '厦门市思明区思明南路515号' },
        { name: '厦门大学', address: '厦门市思明区思明南路422号' },
        { name: '芙蓉隧道', address: '厦门大学校内' }
      ],
      restaurants: [
        {
          name: '南普陀素饼店',
          address: '厦门市思明区思明南路515号南普陀寺内',
          avgPrice: '30元/人',
          recommend: '素饼、素菜自助'
        },
        {
          name: '厦大学生食堂',
          address: '厦门市思明区思明南路422号厦门大学内',
          avgPrice: '20元/人',
          recommend: '沙茶面、煲仔饭'
        }
      ],
      food: '午餐在南普陀素饼店品尝素饼素食；晚餐在厦大附近品尝学生美食',
      accommodation: '厦门市思明区环岛南路海景度假酒店',
      hotelName: '环岛南路海景度假酒店',
      hotelAddress: '厦门市思明区环岛南路海景度假酒店',
      transportSegments: [
        {
          origin: '环岛南路海景度假酒店',
          destination: '南普陀寺',
          mode: '公共交通',
          details: '公交约35分钟，全程约9公里。换乘：步行200米 → 乘坐47路 8站 至厦大西村 → 步行300米',
          duration: '约35分钟',
          cost: '2元',
          notice: '建议预留充足时间，高峰时段注意拥堵'
        },
        {
          origin: '南普陀寺',
          destination: '厦门大学',
          mode: '步行',
          details: '步行约800米，约10分钟',
          duration: '约10分钟',
          cost: '0元',
          notice: '两景点距离较近，步行可达'
        },
        {
          origin: '厦门大学',
          destination: '芙蓉隧道',
          mode: '步行',
          details: '步行约1公里，约12分钟',
          duration: '约12分钟',
          cost: '0元',
          notice: '芙蓉隧道位于厦大校内，需凭预约入校'
        },
        {
          origin: '芙蓉隧道',
          destination: '环岛南路海景度假酒店',
          mode: '公共交通',
          details: '公交约30分钟，全程约8公里',
          duration: '约30分钟',
          cost: '2元',
          notice: '建议预留充足时间，高峰时段注意拥堵'
        }
      ],
      transport: '【当日交通】酒店→南普陀寺：公交约35分钟；南普陀→厦大→芙蓉隧道步行游览。',
      tips: '南普陀寺可登五老峰俯瞰厦大和海景；厦大需提前预约参观'
    },
    {
      day: 4,
      title: '绿野仙踪',
      date: '2024-01-04',
      attractions: [
        { name: '万石植物园', address: '厦门市思明区虎园路25号' },
        { name: '中山路步行街', address: '厦门市思明区中山路' }
      ],
      restaurants: [
        {
          name: '黄则和花生汤店',
          address: '厦门市思明区中山路22-24号',
          avgPrice: '20元/人',
          recommend: '花生汤、烧肉粽'
        },
        {
          name: '好清香大酒楼',
          address: '厦门市思明区中山路118号',
          avgPrice: '70元/人',
          recommend: '佛跳墙、沙茶面'
        }
      ],
      food: '午餐在中山路品尝黄则和花生汤、好清香烧肉粽；晚餐大排档海鲜',
      accommodation: '厦门市思明区环岛南路海景度假酒店',
      hotelName: '环岛南路海景度假酒店',
      hotelAddress: '厦门市思明区环岛南路海景度假酒店',
      transportSegments: [
        {
          origin: '环岛南路海景度假酒店',
          destination: '万石植物园',
          mode: '公共交通',
          details: '公交约40分钟，全程约11公里。换乘：步行200米 → 乘坐29路 10站 至植物园东门 → 步行150米',
          duration: '约40分钟',
          cost: '2元',
          notice: '建议预留充足时间，高峰时段注意拥堵'
        },
        {
          origin: '万石植物园',
          destination: '中山路步行街',
          mode: '公共交通',
          details: '公交约25分钟，全程约5公里。换乘：步行300米 → 乘坐1路 6站 至中山路 → 步行100米',
          duration: '约25分钟',
          cost: '2元',
          notice: '中山路为步行街，车辆无法进入'
        },
        {
          origin: '中山路步行街',
          destination: '环岛南路海景度假酒店',
          mode: '公共交通',
          details: '公交约30分钟，全程约7公里',
          duration: '约30分钟',
          cost: '2元',
          notice: '建议预留充足时间，高峰时段注意拥堵'
        }
      ],
      transport: '【当日交通】酒店→植物园：公交约40分钟；植物园→中山路：公交约25分钟；中山路→酒店：公交约30分钟。',
      tips: '植物园热带雨林区是网红拍照点，建议穿鲜艳衣服；中山路适合购物'
    },
    {
      day: 5,
      title: '嘉庚风韵',
      date: '2024-01-05',
      attractions: [
        { name: '集美学村', address: '厦门市集美区集美学村' },
        { name: '龙舟池', address: '厦门市集美区龙舟池' },
        { name: '归来堂', address: '厦门市集美区归来堂' }
      ],
      restaurants: [
        {
          name: '集美地道小吃店',
          address: '厦门市集美区集美大道166号',
          avgPrice: '35元/人',
          recommend: '闽南小吃、海蛎饼'
        },
        {
          name: '机场简餐餐厅',
          address: '厦门市湖里区高崎国际机场T3航站楼内',
          avgPrice: '45元/人',
          recommend: '牛肉面、沙茶面'
        }
      ],
      food: '午餐在集美品尝地道闽南小吃；晚餐机场附近简餐',
      accommodation: '行程结束，返程回家',
      hotelName: null,
      hotelAddress: null,
      transportSegments: [
        {
          origin: '集美学村',
          destination: '龙舟池',
          mode: '步行',
          details: '步行约600米，约8分钟',
          duration: '约8分钟',
          cost: '0元',
          notice: '两景点距离较近，步行可达'
        },
        {
          origin: '龙舟池',
          destination: '归来堂',
          mode: '步行',
          details: '步行约400米，约5分钟',
          duration: '约5分钟',
          cost: '0元',
          notice: '两景点距离较近，步行可达'
        }
      ],
      transport: '【当日交通】集美学村→龙舟池→归来堂步行游览；返程建议打车或乘机场快线前往机场。',
      tips: '集美学村建筑风格独特，适合拍照；返程预留足够时间前往机场'
    }
  ]
}

/**
 * 规划结果 store（setup store 风格）
 * 管理规划结果缓存，避免短时间内重复请求
 */
export const usePlanResultStore = defineStore('planResult', () => {
  // 当前缓存的规划结果
  const currentResult = ref(null)
  // 缓存对应的 key（planId 或 'latest'）
  const cacheKey = ref('')
  // 缓存写入时间戳
  const cacheTimestamp = ref(0)
  // 待生成的规划参数（由 PlanView 提交，ChecklistView 消费）
  const pendingPayload = ref(null)

  // 是否存在有效缓存：currentResult 非空、cacheKey 已设置且未过期
  const hasCache = computed(
    () =>
      !!currentResult.value &&
      cacheKey.value !== '' &&
      Date.now() - cacheTimestamp.value < CACHE_TTL,
  )

  // 设置待生成的规划参数
  function setPendingPayload(payload) {
    pendingPayload.value = payload
  }

  // 清除待生成参数
  function clearPendingPayload() {
    pendingPayload.value = null
  }

  // 调用生成接口，将结果写入缓存
  async function generatePlanResult(payload) {
    const res = await generatePlan(payload)
    const data = res.data || res
    currentResult.value = data
    cacheKey.value = 'latest'
    cacheTimestamp.value = Date.now()
    pendingPayload.value = null
    return data
  }

  // 获取规划结果（带缓存）
  // - 若 planId 与 cacheKey 相同且缓存未过期，直接返回 currentResult
  // - 否则发起请求：planId 存在则获取指定规划，否则获取最新规划
  async function fetchPlanResult(planId) {
    if (
      planId &&
      planId === cacheKey.value &&
      Date.now() - cacheTimestamp.value < CACHE_TTL
    ) {
      return currentResult.value
    }

    const res = planId ? await getPlanResult(planId) : await getLatestPlanResult()
    // 兼容后端返回结构：直接对象 或 { data: {...} } 包裹
    const data = res.data || res

    currentResult.value = data
    cacheKey.value = planId || 'latest'
    cacheTimestamp.value = Date.now()
    return data
  }

  // 清空缓存
  function clearCache() {
    currentResult.value = null
    cacheKey.value = ''
    cacheTimestamp.value = 0
  }

  // 加载模拟示例数据（用于前端展示参考，无需后端）
  function loadMockData() {
    currentResult.value = MOCK_PLAN_RESULT
    cacheKey.value = 'mock'
    cacheTimestamp.value = Date.now()
    pendingPayload.value = null
  }

  return {
    currentResult,
    cacheKey,
    cacheTimestamp,
    pendingPayload,
    hasCache,
    setPendingPayload,
    clearPendingPayload,
    generatePlanResult,
    fetchPlanResult,
    clearCache,
    loadMockData,
  }
})
