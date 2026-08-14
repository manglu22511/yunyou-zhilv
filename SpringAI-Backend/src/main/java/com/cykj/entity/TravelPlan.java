package com.cykj.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cykj.dto.PlanResultVO;
import com.cykj.mapper.TravelPlanMapper;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 旅行规划实体类
 *
 * <p>对应 MySQL travel_plan 表，采用"查询字段独立建列 + 完整 JSON 存 LONGTEXT"的混合存储策略：
 * <ul>
 *   <li>city、startDate、endDate 等字段作为独立列，支持高效的列表查询和排序</li>
 *   <li>planContent 存储 AI 生成的完整规划 JSON（对应 PlanResultVO），支持灵活的详情查询</li>
 * </ul>
 *
 * <p>使用 MyBatis-Plus 注解自动映射表名和主键策略，Lombok @Data 生成 getter/setter。
 *
 * @see PlanResultVO
 * @see TravelPlanMapper
 */
@Data
@TableName("travel_plan")
public class TravelPlan {

    /** 主键ID，自增，同时作为 planId 返回前端 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关联用户ID（外键，对应 user 表的 id） */
    private Long userId;

    /** 行程标题，由 AI 生成，示例："厦门5日海滨休闲之旅" */
    private String tripTitle;

    /** 目的地城市，示例："厦门" */
    private String city;

    /** 开始日期 */
    private LocalDate startDate;

    /** 结束日期 */
    private LocalDate endDate;

    /** 旅行人数，取值范围 1-10 */
    private Integer travelers;

    /** 节奏偏好，可选值：轻松、适中、紧凑 */
    private String pace;

    /** 住宿偏好，可选值：舒适型、高档型、经济型 */
    private String accommodation;

    /** 用户输入的旅行预算（元） */
    private Integer budget;

    /** 旅行偏好（JSON 数组字符串），示例：["自然风景","美食"] */
    private String travelPreferences;

    /** 饮食偏好（JSON 数组字符串），示例：["清淡","少辣"] */
    private String foodPreferences;

    /** 用户填写的额外要求 */
    private String extraRequirements;

    /**
     * AI 生成的完整规划 JSON
     * <p>对应 PlanResultVO 的 JSON 序列化结果，包含 budget、dailyExpenses、
     * mapPoints、dailyItinerary 等完整规划数据。
     * <p>数据库类型为 LONGTEXT，最大支持 4GB。
     */
    private String planContent;

    /** 记录创建时间，由数据库 DEFAULT CURRENT_TIMESTAMP 自动填充 */
    private LocalDateTime createdAt;
}
