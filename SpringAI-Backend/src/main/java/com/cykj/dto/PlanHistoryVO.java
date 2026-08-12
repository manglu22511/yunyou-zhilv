package com.cykj.dto;

import lombok.Data;

/**
 * 历史规划列表项视图对象
 *
 * <p>用于用户中心页面的历史规划列表展示，仅包含列表所需的精简字段。
 * 不包含完整规划内容（budget、dailyExpenses 等），这些数据通过 getPlanResult 接口获取。
 *
 * <p>前端 UserCenterView.vue 的 fetchHistory() 方法获取此列表，展示城市、日期范围和创建时间。
 *
 * @see PlanServiceImpl#getHistory
 */
@Data
public class PlanHistoryVO {

    /** 规划ID（数据库自增主键的字符串形式） */
    private String planId;

    /** 行程标题，示例："厦门5日海滨休闲之旅" */
    private String tripTitle;

    /** 目的地城市，示例："厦门" */
    private String city;

    /** 开始日期，格式：YYYY-MM-DD */
    private String startDate;

    /** 结束日期，格式：YYYY-MM-DD */
    private String endDate;

    /** 旅行人数 */
    private Integer travelers;

    /** 预算金额（元） */
    private Integer budget;

    /** 创建时间，格式：yyyy-MM-dd HH:mm:ss */
    private String createdAt;
}
