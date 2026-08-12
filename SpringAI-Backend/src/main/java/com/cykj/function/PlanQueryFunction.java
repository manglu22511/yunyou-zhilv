package com.cykj.function;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.cykj.entity.TravelPlan;
import com.cykj.mapper.TravelPlanMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/**
 * 旅行规划数据库查询工具
 *
 * <p>供 Spring AI 大模型调用，用于在对话中查询当前登录用户的历史旅行规划记录。
 * <p>例如用户问"帮我查一下之前规划前往厦门的5日游规划"，大模型会自动调用本工具查询 MySQL travel_plan 表。
 *
 * <p>工具设计要点：
 * <ul>
 *   <li><b>数据隔离</b>：所有查询自动注入 userId = 当前登录用户，不支持跨用户查询</li>
 *   <li><b>参数可选</b>：城市、关键词、行程天数均允许为空，AI 视情况传参</li>
 *   <li><b>人类可读</b>：返回格式化字符串而非 JSON，便于大模型直接解读并组织自然语言回答</li>
 *   <li><b>结果数量限制</b>：单次最多返回 10 条最新记录，避免 Prompt 过长</li>
 * </ul>
 *
 * <p><b>关于 userId 传递</b>：本类不能使用 {@code UserContext}（基于 ThreadLocal，由 LoginInterceptor 在 HTTP 请求线程设置），
 * Spring AI 调用工具时使用的是异步线程，ThreadLocal 无法跨线程传播，导致 userId 为 null。
 * 改用 Spring AI 1.1.x 提供的 {@link ToolContext} 机制：ChatServiceImpl 在调用 ChatClient 时通过
 * {@code .toolContext(Map.of("userId", userId))} 显式传递，工具方法从 {@code toolContext.getContext()} 中读取。
 *
 * <p>由 ChatServiceImpl 通过 .tools(planQueryFunction) 注册到 ChatClient。
 */
@Slf4j
@Component
public class PlanQueryFunction {

    /**
     * ToolContext 中传递 userId 的 key
     */
    public static final String CTX_USER_ID = "userId";

    @Autowired
    private TravelPlanMapper travelPlanMapper;

    /**
     * 按目的地城市查询当前用户的旅行规划（可选按行程天数过滤）
     *
     * <p>适用场景：用户提到具体城市，例如"我之前规划过厦门的行程吗？"
     *
     * @param city        目的地城市（支持模糊匹配），例如 "厦门"、"北京"。若用户未提及城市可传 null
     * @param days        行程天数（可选），例如 5 表示查 5 日游。用于按结束日期-开始日期过滤
     * @param toolContext Spring AI 工具调用上下文，由 ChatServiceImpl 通过 .toolContext() 注入；
     *                    其中必须包含 key="userId" 的当前用户 ID
     * @return 格式化后的规划摘要字符串；无结果时返回友好提示
     */
    @Tool(description = "查询当前登录用户的历史旅行规划记录，按目的地城市（可选）和行程天数（可选）过滤。"
            + "只能查询当前用户自己的规划，不要询问用户 userId；"
            + "若用户未提供城市或天数，请将对应参数置为 null，不要瞎编参数。")
    public String queryPlansByCity(
            @ToolParam(description = "目的地城市名，例如：厦门、北京、上海", required = false) String city,
            @ToolParam(description = "行程天数（结束日期 - 开始日期 + 1），例如 5 表示 5 日游", required = false) Integer days,
            ToolContext toolContext) {
        log.info("[Tool Calling] 调用规划查询工具：按城市 city={}, days={}", city, days);
        Long userId = extractUserId(toolContext);
        if (userId == null) {
            return "未登录或用户上下文缺失，无法查询规划记录。";
        }
        List<TravelPlan> plans = queryPlans(userId, city, null, days);
        return formatPlans(plans, "城市=" + city + (days != null ? ", 天数=" + days : ""));
    }

    /**
     * 按行程标题关键词查询当前用户的旅行规划
     *
     * <p>适用场景：用户提到标题关键词，例如"我之前有一个'厦门5日海滨休闲之旅'的规划，给我看下"
     *
     * @param titleKeyword 行程标题关键词（模糊匹配），例如 "厦门"、"海滨"。若用户未提及关键词可传 null
     * @param toolContext  Spring AI 工具调用上下文，由 ChatServiceImpl 通过 .toolContext() 注入；
     *                     其中必须包含 key="userId" 的当前用户 ID
     * @return 格式化后的规划摘要字符串；无结果时返回友好提示
     */
    @Tool(description = "按行程标题关键词查询当前登录用户的历史旅行规划。"
            + "只能查询当前用户自己的规划，不要询问用户 userId；"
            + "若用户未提供关键词，请将参数置为 null。")
    public String queryPlansByTitle(
            @ToolParam(description = "行程标题关键词，例如：厦门、海滨、亲子", required = false) String titleKeyword,
            ToolContext toolContext) {
        log.info("[Tool Calling] 调用规划查询工具：按标题关键词 keyword={}", titleKeyword);
        Long userId = extractUserId(toolContext);
        if (userId == null) {
            return "未登录或用户上下文缺失，无法查询规划记录。";
        }
        List<TravelPlan> plans = queryPlans(userId, null, titleKeyword, null);
        return formatPlans(plans, "标题关键词=" + titleKeyword);
    }

    /**
     * 从 ToolContext 中安全提取 userId
     *
     * @param toolContext 工具调用上下文，可能为 null
     * @return userId；若缺失或类型不符则返回 null
     */
    private Long extractUserId(ToolContext toolContext) {
        if (toolContext == null) {
            log.warn("[Tool Calling] ToolContext 为空，无法获取 userId");
            return null;
        }
        Map<String, Object> ctx = toolContext.getContext();
        if (ctx == null) {
            log.warn("[Tool Calling] ToolContext.getContext() 为空，无法获取 userId");
            return null;
        }
        Object value = ctx.get(CTX_USER_ID);
        if (value == null) {
            log.warn("[Tool Calling] ToolContext 中缺少 key='{}'，无法获取 userId", CTX_USER_ID);
            return null;
        }
        if (value instanceof Long) {
            return (Long) value;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        if (value instanceof String) {
            try {
                return Long.parseLong((String) value);
            } catch (NumberFormatException e) {
                log.warn("[Tool Calling] ToolContext userId 字符串无法解析: {}", value);
                return null;
            }
        }
        log.warn("[Tool Calling] ToolContext userId 类型不支持: {}", value.getClass());
        return null;
    }

    /**
     * 通用查询：拼接 userId 过滤、city/title 模糊匹配、按 days 过滤、按创建时间倒序、限制 10 条
     *
     * @param userId       当前用户 ID（强制传入，保证数据隔离）
     * @param city         城市模糊匹配条件，null 表示不过滤
     * @param titleKeyword 标题模糊匹配条件，null 表示不过滤
     * @param days         行程天数过滤（endDate - startDate + 1），null 表示不过滤
     * @return 命中的规划记录列表
     */
    private List<TravelPlan> queryPlans(Long userId, String city, String titleKeyword, Integer days) {
        if (userId == null) {
            return List.of();
        }

        QueryWrapper<TravelPlan> wrapper = new QueryWrapper<>();
        wrapper.eq("user_id", userId)
                .like(city != null && !city.isBlank(), "city", city)
                .like(titleKeyword != null && !titleKeyword.isBlank(), "trip_title", titleKeyword)
                .orderByDesc("created_at")
                .last("LIMIT 10");

        List<TravelPlan> plans = travelPlanMapper.selectList(wrapper);

        // 在内存中按行程天数过滤（避免在 SQL 中做日期运算）
        if (days != null && plans != null && !plans.isEmpty()) {
            int target = days;
            plans.removeIf(p -> p.getStartDate() == null
                    || p.getEndDate() == null
                    || (int) ChronoUnit.DAYS.between(p.getStartDate(), p.getEndDate()) + 1 != target);
        }
        return plans == null ? List.of() : plans;
    }

    /**
     * 将规划列表格式化为可读的摘要字符串
     *
     * @param plans 规划记录列表
     * @param condition 触发本次查询的条件描述（用于提示）
     * @return 格式化字符串
     */
    private String formatPlans(List<TravelPlan> plans, String condition) {
        if (plans.isEmpty()) {
            return "未找到当前用户匹配的旅行规划记录（条件：" + condition + "）。请告知用户目前没有相关规划。";
        }

        StringJoiner joiner = new StringJoiner("\n");
        joiner.add("【查询条件】" + condition);
        joiner.add("【共找到 " + plans.size() + " 条规划记录，按创建时间倒序】");
        for (int i = 0; i < plans.size(); i++) {
            TravelPlan p = plans.get(i);
            String dateRange = (p.getStartDate() != null && p.getEndDate() != null)
                    ? p.getStartDate() + " ~ " + p.getEndDate()
                    : "未提供日期";
            long tripDays = (p.getStartDate() != null && p.getEndDate() != null)
                    ? ChronoUnit.DAYS.between(p.getStartDate(), p.getEndDate()) + 1
                    : 0;
            joiner.add(String.format(
                    "%d. 标题：%s | 目的地：%s | 日期：%s | 行程：%d 日 | 人数：%d 人 | 预算：%d 元 | 创建时间：%s",
                    i + 1,
                    nullSafe(p.getTripTitle()),
                    nullSafe(p.getCity()),
                    dateRange,
                    tripDays,
                    p.getTravelers() == null ? 0 : p.getTravelers(),
                    p.getBudget() == null ? 0 : p.getBudget(),
                    p.getCreatedAt() == null ? "未知" : p.getCreatedAt().toString().replace('T', ' ')));
        }
        joiner.add("请基于以上信息整理后回答用户，可突出最匹配的一条规划的详情。");
        return joiner.toString();
    }

    private String nullSafe(String s) {
        return s == null || s.isBlank() ? "未提供" : s;
    }
}
