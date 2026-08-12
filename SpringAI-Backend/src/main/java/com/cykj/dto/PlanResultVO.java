package com.cykj.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

/**
 * 规划结果响应视图对象（完整）
 *
 * <p>包含 AI 生成的旅行规划全部数据，字段命名与前端 planResultStore 的 MOCK_PLAN_RESULT 保持一致。
 * 同时作为 MySQL travel_plan 表 plan_content 列的 JSON 序列化/反序列化目标类。
 *
 * <p>前端 ChecklistView.vue 及其 5 个子组件（TripOverview、BudgetDetail、DailyExpenses、
 * MapPoints、DailyItinerary）均依赖此对象的字段结构进行渲染。
 *
 * @see PlanServiceImpl#generatePlan
 */
@Data
public class PlanResultVO {

    /** 规划ID（数据库自增主键的字符串形式） */
    private String planId;

    /** 行程标题，格式示例："厦门5日海滨休闲之旅" */
    private String tripTitle;

    /** 日期范围，格式示例："2024-01-01 ~ 2024-01-05" */
    private String dateRange;

    /** 旅行地点列表，示例：["厦门", "鼓浪屿", "曾厝垵"] */
    private List<String> locations;

    /** 旅行提示（多条建议用分号分隔） */
    private String travelTips;

    /** 预算明细（门票、酒店、餐饮、交通四项） */
    private BudgetVO budget;

    /** 按天花费明细列表，与行程天数一一对应 */
    private List<DailyExpenseVO> dailyExpenses;

    /** 地图点位信息列表，按天分组的景点信息 */
    private List<MapPointVO> mapPoints;

    /** 每日行程详情列表，包含景点、餐饮、住宿、交通、建议等 */
    private List<ItineraryDayVO> dailyItinerary;

    // ========== 内部静态类 ==========

    /**
     * 预算明细
     * <p>四项预算之和应接近用户输入的总预算金额
     */
    @Data
    public static class BudgetVO {
        /** 景点门票总金额（元） */
        private Integer tickets;
        /** 酒店住宿总金额（元） */
        private Integer hotel;
        /** 餐饮总金额（元） */
        private Integer food;
        /** 交通总金额（元） */
        private Integer transport;
    }

    /**
     * 按天花费明细
     * <p>记录每天在门票、餐饮、交通、住宿四个维度的花费
     */
    @Data
    public static class DailyExpenseVO {
        /** 日期，格式：YYYY-MM-DD */
        private String date;
        /** 当日门票费用（元） */
        private Integer tickets;
        /** 当日餐饮费用（元） */
        private Integer food;
        /** 当日交通费用（元） */
        private Integer transport;
        /** 当日住宿费用（元） */
        private Integer hotel;
    }

    /**
     * 地图点位信息（按天分组）
     * <p>用于前端 MapPoints 组件渲染每天的景点卡片
     */
    @Data
    public static class MapPointVO {
        /** 日期，格式：YYYY-MM-DD */
        private String date;
        /** 当天的景点列表 */
        private List<AttractionVO> attractions;
    }

    /**
     * 地图景点信息
     * <p>包含景点主题分类、详细地址和简介
     */
    @Data
    public static class AttractionVO {
        /** 景点主题标题，示例："老厦门记忆" */
        private String theme;
        /** 景点名称，示例："沙坡尾"，用于与 theme 组合展示为"老厦门记忆•沙坡尾" */
        private String name;
        /** 景点详细地址，示例："厦门市思明区环岛路白城沙滩" */
        private String address;
        /** 景点简介 */
        private String intro;
        /** 经度（后端地理编码回填，前端地图可直接用坐标初始化） */
        private Double lng;
        /** 纬度（后端地理编码回填，前端地图可直接用坐标初始化） */
        private Double lat;
    }

    /**
     * 每日行程详情
     * <p>用于前端 DailyItinerary 组件渲染时间线，包含每天的完整行程安排
     */
    @Data
    public static class ItineraryDayVO {
        /** 第几天（从 1 开始） */
        private Integer day;
        /** 当日标题，示例："初识鹭岛" */
        private String title;
        /** 日期，格式：YYYY-MM-DD */
        private String date;
        /** 当天景点列表（含名称和地址） */
        private List<ItineraryAttractionVO> attractions;
        /** 餐饮建议（旧版字符串，AI 或后端生成，restaurants 缺失时前端回退展示） */
        private String food;
        /** 结构化餐饮推荐列表（含名称、详细地址、人均消费、推荐菜） */
        private List<RestaurantVO> restaurants;
        /** 住宿安排，格式规范为"市+区+酒店名称+详细地址" */
        private String accommodation;
        /** 酒店名称（后端从住宿信息推导，用于交通表格出发地/目的地展示） */
        private String hotelName;
        /** 酒店详细地址（后端规范化后用于酒店往返路线查询） */
        private String hotelAddress;
        /** 交通信息（旧版字符串，transportSegments 缺失时前端回退展示） */
        private String transport;
        /** 结构化交通段列表（表格数据：出发地/目的地/方式/路线详情/耗时/费用/注意事项） */
        private List<TransportSegmentVO> transportSegments;
        /** 当日旅行建议 */
        private String tips;
    }

    /**
     * 交通段信息（每日交通表格的一行）
     * <p>由后端在规划生成后逐段调用高德路径规划接口回填，覆盖酒店往返与景点间换乘。
     */
    @Data
    @AllArgsConstructor
    public static class TransportSegmentVO {
        /** 出发地（酒店名称或景点名称） */
        private String origin;
        /** 目的地（景点名称或酒店名称） */
        private String destination;
        /** 交通方式，如：公共交通 / 步行 / 驾车 */
        private String mode;
        /** 路线详情（高德返回的换乘/步行描述，失败时为失败原因） */
        private String details;
        /** 预计耗时，示例："约25分钟" */
        private String duration;
        /** 费用，示例："2元" / "0元" */
        private String cost;
        /** 注意事项，示例："高峰时段注意拥堵，建议预留充足时间" */
        private String notice;
    }

    /**
     * 餐馆推荐信息
     * <p>由 AI 生成，包含详细地址（精确到街道门牌号）与人均消费（当地货币单位）。
     */
    @Data
    public static class RestaurantVO {
        /** 餐馆名称 */
        private String name;
        /** 详细地址（精确到街道门牌号） */
        private String address;
        /** 人均消费（当地货币单位，如"58元/人"） */
        private String avgPrice;
        /** 推荐菜 / 招牌菜 */
        private String recommend;
    }

    /**
     * 行程景点信息（简化版）
     * <p>仅包含景点名称和地址，用于每日行程时间线展示
     */
    @Data
    public static class ItineraryAttractionVO {
        /** 景点名称 */
        private String name;
        /** 景点地址 */
        private String address;
    }
}
