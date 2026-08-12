package com.cykj.dto;

import com.cykj.service.impl.PlanServiceImpl;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 生成旅行规划请求 DTO
 *
 * <p>前端 PlanView.vue 表单提交的数据结构，通过 @Valid 注解进行 Jakarta Validation 校验。
 * 必填字段（city、startDate、endDate、travelers、pace、accommodation、budget）由前端表单规则和
 * 后端校验双重保障；可选字段（travelPreferences、foodPreferences、extraRequirements）可为空。
 *
 * @see PlanServiceImpl#generatePlan
 */
@Data
public class GeneratePlanRequest {

    /** 目的地城市名称，示例："厦门"、"北京" */
    @NotBlank(message = "城市名称不能为空")
    private String city;

    /** 开始日期，格式：YYYY-MM-DD，须为今天或之后 */
    @NotBlank(message = "开始日期不能为空")
    private String startDate;

    /** 结束日期，格式：YYYY-MM-DD，须晚于 startDate */
    @NotBlank(message = "结束日期不能为空")
    private String endDate;

    /** 旅行人数，取值范围 1-10 */
    @NotNull(message = "旅行人数不能为空")
    @Min(value = 1, message = "旅行人数至少为1")
    private Integer travelers;

    /** 节奏偏好，可选值：轻松、适中、紧凑 */
    @NotBlank(message = "节奏偏好不能为空")
    private String pace;

    /** 住宿偏好，可选值：舒适型、高档型、经济型 */
    @NotBlank(message = "住宿偏好不能为空")
    private String accommodation;

    /** 旅行预算（元），必须大于 0 */
    @NotNull(message = "预算不能为空")
    @Min(value = 1, message = "预算必须大于 0")
    private Integer budget;

    /** 旅行偏好多选，可选值：自然风景、拍照、美食、古镇、休闲、小资 */
    private List<String> travelPreferences;

    /** 饮食偏好多选，可选值：少辣、重辣、清淡 */
    private List<String> foodPreferences;

    /** 额外要求，最多 500 字符 */
    private String extraRequirements;
}
