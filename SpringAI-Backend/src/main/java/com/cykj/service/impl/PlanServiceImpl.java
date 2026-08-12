package com.cykj.service.impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.parser.ParserConfig;
import com.alibaba.fastjson.parser.Feature;
import com.cykj.dto.GeneratePlanRequest;
import com.cykj.dto.PlanHistoryVO;
import com.cykj.dto.PlanResultVO;
import com.cykj.entity.TravelPlan;
import com.cykj.exception.BusinessException;
import com.cykj.mapper.TravelPlanMapper;
import com.cykj.service.AmapGeocodeService;
import com.cykj.service.AmapRouteService;
import com.cykj.service.PlanService;
import com.cykj.util.UserContext;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 旅行规划服务实现类
 *
 * <p>核心职责：
 * <ul>
 *   <li>接收用户旅行偏好参数，构建结构化 Prompt 调用 AI 大模型生成旅行规划</li>
 *   <li>解析 AI 返回的 JSON 数据，持久化至 MySQL（travel_plan 表）</li>
 *   <li>提供历史规划查询、指定规划详情查询、最新规划查询等能力</li>
 * </ul>
 *
 * <p>数据流向：前端表单参数 → GeneratePlanRequest → Prompt 构建 → AI 调用 → JSON 解析 → MySQL 存储 → PlanResultVO 返回
 *
 * <p>已知限制：
 * <ul>
 *   <li>AI 返回的 JSON 格式不保证 100% 符合预期，通过 extractJson() 兼容处理</li>
 *   <li>规划生成为同步阻塞调用，AI 响应时间取决于模型服务端性能（可能耗时 30s+）</li>
 *   <li>plan_content 使用 LONGTEXT 存储完整 JSON，单条记录最大支持 4GB</li>
 * </ul>
 *
 * @see PlanService
 * @see PlanResultVO
 */
@Slf4j
@Service
public class PlanServiceImpl implements PlanService {

    /**
     * Spring AI 聊天客户端，由 AiConfig 配置注入
     * required = false：当 AI 服务不可用时（如未配置 API Key），应用仍可正常启动
     */
    @Autowired(required = false)
    private ChatClient chatClient;

    /** MyBatis-Plus 自动生成基础 CRUD 的 Mapper */
    @Autowired
    private TravelPlanMapper travelPlanMapper;

    /** 高德地理编码服务：生成规划后批量解析景点地址为经纬度，避免前端逐个解析导致卡顿 */
    @Autowired
    private AmapGeocodeService amapGeocodeService;

    /** 高德路径规划服务：生成规划后逐段查询每日景点间真实交通路线，回填 dailyItinerary.transport */
    @Autowired
    private AmapRouteService amapRouteService;

    /** 日期格式化器，用于解析前端传入的 "yyyy-MM-dd" 格式日期字符串 */
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    /** 日期时间格式化器，用于格式化 createdAt 字段为 "yyyy-MM-dd HH:mm:ss" */
    private static final DateTimeFormatter DATETIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 无实际住宿的文案关键词（如最后一天返程），命中时该天不参与酒店往返交通 */
    private static final String[] NO_STAY_KEYWORDS = {"行程结束", "返程", "离开", "回家", "退房"};

    /**
     * 匹配 markdown 代码块中包裹的 JSON 内容
     * AI 模型有时会在 JSON 外层包裹 ```json ... ``` 标记，需要提取内部 JSON
     * 捕获组(1)为花括号内的 JSON 主体
     */
    private static final Pattern JSON_BLOCK_PATTERN = Pattern.compile(
            "```(?:json)?\\s*\\n?(\\{[\\s\\S]*?\\})\\s*\\n?```", Pattern.DOTALL);

    /**
     * 生成旅行规划
     *
     * <p>处理流程：
     * <ol>
     *   <li>校验用户登录状态</li>
     *   <li>根据用户输入参数构建结构化 Prompt</li>
     *   <li>调用 AI 大模型获取规划内容（同步阻塞）</li>
     *   <li>从 AI 返回内容中提取并解析 JSON</li>
     *   <li>将规划数据持久化至 MySQL</li>
     *   <li>返回完整规划结果（含 planId）</li>
     * </ol>
     *
     * @param request 旅行规划请求参数，包含城市、日期、人数、偏好等信息
     * @return PlanResultVO 完整的规划结果，包含行程概览、预算、每日花费、地图点位、每日行程
     * @throws BusinessException 401 若用户未登录
     * @throws BusinessException 500 若 AI 服务不可用、调用失败或返回格式异常
     */
    @Override
    public PlanResultVO generatePlan(GeneratePlanRequest request) {
        Long userId = UserContext.getCurrentId();
        if (userId == null) throw new BusinessException(401, "请重新登录");

        if (chatClient == null) {
            throw new BusinessException(500, "AI 服务暂不可用，请稍后再试");
        }

        // 1. 构建发送给 AI 的结构化提示词
        String prompt = buildPrompt(request);

        // 2. 调用 AI 大模型生成规划（同步阻塞，耗时取决于模型响应速度）
        String aiContent;
        try {
            aiContent = chatClient.prompt()
                    .user(prompt)
                    .call()
                    .content();
            log.debug("AI 原始返回内容长度: {}, 前200字符: {}",
                    aiContent != null ? aiContent.length() : 0,
                    aiContent != null && aiContent.length() > 200 ? aiContent.substring(0, 200) + "..." : aiContent);
        } catch (Exception e) {
            log.error("AI 生成规划失败: {}", e.getMessage(), e);
            throw new BusinessException(500, "AI 规划生成失败，请稍后重试");
        }

        if (aiContent == null || aiContent.isBlank()) {
            log.error("AI 返回内容为空。Prompt前200字符: {}", prompt.substring(0, Math.min(200, prompt.length())));
            throw new BusinessException(500, "AI 返回内容为空，请重试");
        }

        // 3. 从 AI 返回内容中提取 JSON 并反序列化为 PlanResultVO
        //    兼容纯 JSON 和 markdown 代码块包裹两种情况
        String jsonStr = extractJson(aiContent);
        log.info("AI 返回的 JSON (前500字符): {}", jsonStr.length() > 500 ? jsonStr.substring(0, 500) + "..." : jsonStr);
        PlanResultVO result;
        try {
            // 使用宽容模式解析：忽略不匹配的字段、允许字符串转数字等
            result = JSON.parseObject(jsonStr, PlanResultVO.class,
                    Feature.IgnoreNotMatch,
                    Feature.InternFieldNames,
                    Feature.UseBigDecimal);
        } catch (Exception e) {
            log.warn("首次 JSON 解析失败，准备重试。错误: {}", e.getMessage());
            // 重试一次：重新请求 AI 生成规划
            result = retryGeneratePlan(request);
        }

        if (result == null) {
            throw new BusinessException(500, "AI 生成的规划格式异常，请重试");
        }

        // 4. 补充日期范围字段（AI 可能未返回此字段）
        String dateRange = request.getStartDate() + " ~ " + request.getEndDate();
        result.setDateRange(dateRange);

        // 4.1 批量地理编码：将各景点地址解析为经纬度并回填，前端地图可直接用坐标初始化
        enrichCoordinates(result);

        // 4.2 餐饮兜底：AI 返回结构化 restaurants 但未生成 food 文本时生成兼容字符串
        backfillFood(result);

        // 4.3 回填每日交通信息：酒店往返 + 景点间换乘，覆盖 AI 生成的 transport 字段
        enrichTransport(result);

        // 5. 构建 TravelPlan 实体并持久化至 MySQL
        //    将完整规划 JSON 存入 plan_content，同时提取关键查询字段存入独立列
        TravelPlan plan = new TravelPlan();
        plan.setUserId(userId);
        plan.setTripTitle(result.getTripTitle());
        plan.setCity(request.getCity());
        plan.setStartDate(LocalDate.parse(request.getStartDate(), DATE_FMT));
        plan.setEndDate(LocalDate.parse(request.getEndDate(), DATE_FMT));
        plan.setTravelers(request.getTravelers());
        plan.setPace(request.getPace());
        plan.setAccommodation(request.getAccommodation());
        plan.setBudget(request.getBudget());
        // List 类型偏好序列化为 JSON 数组字符串存储
        plan.setTravelPreferences(request.getTravelPreferences() != null
                ? JSONArray.toJSONString(request.getTravelPreferences()) : null);
        plan.setFoodPreferences(request.getFoodPreferences() != null
                ? JSONArray.toJSONString(request.getFoodPreferences()) : null);
        plan.setExtraRequirements(request.getExtraRequirements());
        plan.setPlanContent(JSON.toJSONString(result));

        travelPlanMapper.insert(plan);

        // 6. 将数据库自增 ID 回填到结果中作为 planId
        result.setPlanId(String.valueOf(plan.getId()));

        // 7. 重新存储（带 planId 的完整 JSON），确保后续查询时 plan_content 包含 planId
        plan.setPlanContent(JSON.toJSONString(result));
        travelPlanMapper.updateById(plan);

        return result;
    }

    /**
     * 获取当前用户的历史规划列表
     *
     * <p>查询当前登录用户的所有旅行规划记录，按创建时间倒序排列。
     * 返回精简的列表视图（不含完整规划内容），用于用户中心的历史记录展示。
     *
     * @return List&lt;PlanHistoryVO&gt; 历史规划列表，按创建时间倒序
     * @throws BusinessException 401 若用户未登录
     */
    @Override
    public List<PlanHistoryVO> getHistory() {
        Long userId = UserContext.getCurrentId();
        if (userId == null) throw new BusinessException(401, "请重新登录");

        // 构建查询条件：当前用户 + 按创建时间倒序
        QueryWrapper<TravelPlan> wrapper = new QueryWrapper<>();
        wrapper.eq("user_id", userId).orderByDesc("created_at");
        List<TravelPlan> plans = travelPlanMapper.selectList(wrapper);

        return plans.stream().map(this::toHistoryVO).collect(Collectors.toList());
    }

    /**
     * 获取指定规划的完整详情
     *
     * <p>根据规划 ID 查询完整规划数据，包含权限校验（只能访问自己的规划）。
     * 从 plan_content JSON 字符串反序列化为完整的 PlanResultVO。
     *
     * @param planId 规划记录的数据库主键 ID
     * @return PlanResultVO 完整的规划结果
     * @throws BusinessException 401 若用户未登录
     * @throws BusinessException 404 若规划记录不存在
     * @throws BusinessException 403 若规划不属于当前用户
     * @throws BusinessException 500 若 plan_content JSON 解析失败
     */
    @Override
    public PlanResultVO getPlanResult(Long planId) {
        Long userId = UserContext.getCurrentId();
        if (userId == null) throw new BusinessException(401, "请重新登录");

        TravelPlan plan = travelPlanMapper.selectById(planId);
        if (plan == null) {
            throw new BusinessException(404, "规划记录不存在");
        }
        // 权限校验：确保只能访问自己创建的规划
        if (!plan.getUserId().equals(userId)) {
            throw new BusinessException(403, "无权访问该规划");
        }

        return parsePlanContent(plan);
    }

    /**
     * 获取当前用户最新一条规划
     *
     * <p>查询当前登录用户最近创建的一条规划记录。
     * 用于前端从规划表单页跳转到结果页时自动加载最新结果。
     *
     * @return PlanResultVO 最新的完整规划结果
     * @throws BusinessException 401 若用户未登录
     * @throws BusinessException 404 若用户没有任何规划记录
     */
    @Override
    public PlanResultVO getLatestPlanResult() {
        Long userId = UserContext.getCurrentId();
        if (userId == null) throw new BusinessException(401, "请重新登录");

        // 按创建时间倒序取第一条（LIMIT 1 通过 MyBatis-Plus 的 last() 方法注入）
        QueryWrapper<TravelPlan> wrapper = new QueryWrapper<>();
        wrapper.eq("user_id", userId).orderByDesc("created_at").last("LIMIT 1");
        TravelPlan plan = travelPlanMapper.selectOne(wrapper);

        if (plan == null) {
            throw new BusinessException(404, "暂无规划记录");
        }

        return parsePlanContent(plan);
    }

    /**
     * 删除指定规划
     *
     * <p>根据规划 ID 删除规划记录，仅允许删除自己创建的规划。
     * 删除前会进行权限校验，确保规划属于当前登录用户。
     *
     * @param planId 规划记录的数据库主键 ID
     * @throws BusinessException 401 若用户未登录
     * @throws BusinessException 404 若规划记录不存在
     * @throws BusinessException 403 若规划不属于当前用户
     */
    @Override
    public void deletePlan(Long planId) {
        Long userId = UserContext.getCurrentId();
        if (userId == null) {
            throw new BusinessException(401, "请重新登录");
        }

        // 查询规划记录
        TravelPlan plan = travelPlanMapper.selectById(planId);
        if (plan == null) {
            throw new BusinessException(404, "规划记录不存在");
        }

        // 权限校验：只能删除自己的规划
        if (!plan.getUserId().equals(userId)) {
            throw new BusinessException(403, "无权删除该规划");
        }

        // 执行删除
        int rows = travelPlanMapper.deleteById(planId);
        if (rows <= 0) {
            throw new BusinessException(500, "删除失败，请重试");
        }

        log.info("用户 {} 删除规划 {} 成功", userId, planId);
    }

    // ========== 内部方法 ==========

    /**
     * 构建发送给 AI 的结构化提示词
     *
     * <p>将用户输入的旅行偏好参数格式化为 Prompt 文本，包含：
     * <ul>
     *   <li>角色设定（专业旅行规划师）</li>
     *   <li>用户需求参数（目的地、日期、人数、偏好等）</li>
     *   <li>严格的 JSON 输出格式约束（含完整 Schema 示例）</li>
     *   <li>业务规则约束（预算分配、每日花费平衡等）</li>
     * </ul>
     *
     * @param req 用户提交的旅行规划请求参数
     * @return 构建完成的 Prompt 文本字符串
     */
    private String buildPrompt(GeneratePlanRequest req) {
        StringBuilder sb = new StringBuilder();

        // ===== 1. 角色设定 =====
        sb.append("你是一个专业的旅行规划数据生成器。你只输出合法的JSON数据，不输出任何其他文字。\n\n");

        // ===== 2. 用户需求 =====
        sb.append("【用户需求】\n");
        sb.append("- 目的地：").append(req.getCity()).append("\n");
        sb.append("- 日期：").append(req.getStartDate()).append(" 至 ").append(req.getEndDate()).append("\n");
        sb.append("- 人数：").append(req.getTravelers()).append("人\n");
        sb.append("- 节奏偏好：").append(req.getPace()).append("\n");
        sb.append("- 住宿偏好：").append(req.getAccommodation()).append("\n");
        sb.append("- 预算：").append(req.getBudget()).append("元\n");

        if (req.getTravelPreferences() != null && !req.getTravelPreferences().isEmpty()) {
            sb.append("- 旅行偏好：").append(String.join("、", req.getTravelPreferences())).append("\n");
        }
        if (req.getFoodPreferences() != null && !req.getFoodPreferences().isEmpty()) {
            sb.append("- 饮食偏好：").append(String.join("、", req.getFoodPreferences())).append("\n");
        }
        if (req.getExtraRequirements() != null && !req.getExtraRequirements().isBlank()) {
            sb.append("- 额外要求：").append(req.getExtraRequirements()).append("\n");
        }

        // ===== 3. 输出约束 =====
        sb.append("\n【输出规则】\n");
        sb.append("- 只输出一个完整的JSON对象，不要输出其他任何文字\n");
        sb.append("- 直接输出结果，不要输出任何思考、分析或解释过程\n");
        sb.append("- 数字必须是整数类型（如5000），不要用引号包裹\n");
        sb.append("- 日期格式必须为 YYYY-MM-DD\n");
        sb.append("- 确保所有括号正确闭合\n");

        // ===== 4. JSON 结构定义 =====
        sb.append("\n【JSON结构】\n");
        sb.append("{\n");
        sb.append("  \"tripTitle\": \"行程标题\",\n");
        sb.append("  \"locations\": [\"地点\"],\n");
        sb.append("  \"travelTips\": \"旅行提示\",\n");
        sb.append("  \"budget\": { \"tickets\": 整数, \"hotel\": 整数, \"food\": 整数, \"transport\": 整数 },\n");
        sb.append("  \"dailyExpenses\": [{ \"date\": \"YYYY-MM-DD\", \"tickets\": 整数, \"food\": 整数, \"transport\": 整数, \"hotel\": 整数 }],\n");
        sb.append("  \"mapPoints\": [{ \"date\": \"YYYY-MM-DD\", \"attractions\": [{ \"theme\": \"主题标题\", \"name\": \"景点名称\", \"address\": \"省+市+区完整地址\", \"intro\": \"简介\" }] }],\n");
        sb.append("  \"dailyItinerary\": [{ \"day\": 整数, \"title\": \"标题\", \"date\": \"YYYY-MM-DD\",\n");
        sb.append("    \"attractions\": [{ \"name\": \"景点名称\", \"address\": \"省+市+区完整地址\" }],\n");
        sb.append("    \"restaurants\": [{ \"name\": \"餐馆名称\", \"address\": \"精确到街道门牌号的详细地址\", \"avgPrice\": \"人均消费如58元/人\", \"recommend\": \"招牌推荐菜\" }],\n");
        sb.append("    \"food\": \"餐饮文字简述\",\n");
        sb.append("    \"accommodation\": \"市+区+酒店名称+详细地址\",\n");
        sb.append("    \"transport\": \"交通文字简述\",\n");
        sb.append("    \"tips\": \"当日建议\" }]\n");
        sb.append("}\n");

        // ===== 5. 业务规则 =====
        sb.append("\n【业务规则】\n");
        sb.append("- budget四项之和必须等于").append(req.getBudget()).append("元\n");
        sb.append("- 每天都必须有对应的mapPoints和dailyItinerary\n");
        sb.append("- 每天至少包含1个景点\n");
        sb.append("- 所有景点的address必须包含完整的省、市、区（县）三级行政区划和具体地点，格式如\"广东省广州市天河区珠江新城\"，禁止只写景点名称或\"XX景区\"这类无法定位的模糊地址\n");
        sb.append("- mapPoints中每个景点必须包含name字段（该景点的具体名称，如\"沙坡尾\"）和theme字段（该景点的主题标题，如\"老厦门记忆\"），同一景点的name必须与dailyItinerary中对应景点的name保持一致\n");
        sb.append("- mapPoints和dailyItinerary中同一景点的address必须保持一致\n");
        sb.append("- dailyItinerary中restaurants为当天推荐的餐馆列表（至少2家），每家必须包含name（餐馆名称）、address（精确到街道门牌号的详细地址，如\"厦门市思明区中山路115号\"）、avgPrice（人均消费，当地货币单位为元，如\"58元/人\"）、recommend（招牌推荐菜）\n");
        sb.append("- dailyItinerary中accommodation必须包含市、区两级行政区划和具体酒店名称，格式如\"厦门市思明区环岛南路海景酒店\"，禁止使用\"继续入住XX民宿\"等缺少市、区地址的模糊表述；最后一天如无住宿安排可填\"行程结束，返程回家\"\n");

        return sb.toString();
    }

    /**
     * 从 AI 返回内容中提取 JSON 字符串
     *
     * <p>AI 模型有时不严格遵循"只返回纯 JSON"的指令，可能在 JSON 外层添加
     * markdown 代码块标记或额外说明文字。此方法通过三级容错策略提取 JSON：
     * <ol>
     *   <li>优先匹配 ```json ... ``` 代码块中的 JSON</li>
     *   <li>其次定位第一个 '{' 和最后一个 '}' 之间的内容</li>
     *   <li>兜底返回原始内容（交给后续 JSON 解析器处理）</li>
     * </ol>
     *
     * @param content AI 返回的原始文本内容
     * @return 提取出的 JSON 字符串
     */
    private String extractJson(String content) {
        String trimmed = content.trim();

        // 策略1：匹配 markdown 代码块中的 JSON（最常见的情况）
        Matcher matcher = JSON_BLOCK_PATTERN.matcher(trimmed);
        if (matcher.find()) {
            return sanitizeJson(matcher.group(1));
        }

        // 策略2：定位花括号包裹的 JSON 对象（处理 AI 在 JSON 前后添加说明文字的情况）
        int start = trimmed.indexOf('{');
        int end = trimmed.lastIndexOf('}');
        if (start != -1 && end != -1 && end > start) {
            return sanitizeJson(trimmed.substring(start, end + 1));
        }

        // 策略3：兜底返回原始内容
        return sanitizeJson(trimmed);
    }

    /**
     * 清理 JSON 字符串中的非法字符
     *
     * <p>AI 模型有时会在 JSON 中混入控制字符（如 NUL、SOH 等不可见字符），
     * 导致 FastJson 解析时抛出 JSONException。此方法移除这些非法字符，
     * 同时保留合法的 JSON 空白字符（空格、制表符、换行符）。
     *
     * @param json 原始 JSON 字符串
     * @return 清理后的 JSON 字符串
     */
    private String sanitizeJson(String json) {
        if (json == null || json.isEmpty()) {
            return json;
        }
        StringBuilder sb = new StringBuilder(json.length());
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            // 保留合法字符：普通字符 + 合法空白（空格、制表符、换行、回车）
            if (c >= 0x20 || c == 0x09 || c == 0x0A || c == 0x0D) {
                sb.append(c);
            }
            // 跳过其他控制字符 (0x00-0x08, 0x0B, 0x0C, 0x0E-0x1F)
        }
        // 移除尾部逗号（AI 有时会在数组/对象末尾添加多余逗号）
        String result = sb.toString();
        result = result.replaceAll(",\\s*([}\\]])", "$1");
        // 尝试修复截断的 JSON：补全未闭合的括号
        result = fixTruncatedJson(result);
        return result;
    }

    /**
     * 尝试修复因 AI 输出截断导致的不完整 JSON
     *
     * <p>AI 模型有时会因为 token 限制导致输出被截断，JSON 末尾缺少闭合括号。
     * 此方法通过计数未匹配的括号来自动补全。
     *
     * @param json 可能被截断的 JSON 字符串
     * @return 补全闭合括号后的 JSON 字符串
     */
    private String fixTruncatedJson(String json) {
        int braceCount = 0;   // 花括号计数
        int bracketCount = 0; // 方括号计数
        boolean inString = false;
        boolean escaped = false;

        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (escaped) {
                escaped = false;
                continue;
            }
            if (c == '\\' && inString) {
                escaped = true;
                continue;
            }
            if (c == '"') {
                inString = !inString;
                continue;
            }
            if (inString) continue;

            if (c == '{') braceCount++;
            else if (c == '}') braceCount--;
            else if (c == '[') bracketCount++;
            else if (c == ']') bracketCount--;
        }

        // 如果有未闭合的括号，尝试补全
        if (braceCount > 0 || bracketCount > 0) {
            log.warn("检测到 JSON 截断：未闭合花括号 {} 个，方括号 {} 个，尝试自动补全", braceCount, bracketCount);
            StringBuilder fixed = new StringBuilder(json.trim());
            // 移除末尾可能的不完整内容（最后一个不完整的字段值）
            String trimmed = fixed.toString().trim();
            // 如果末尾不是 } 或 ] 或 "，说明截断在值中间，需要先闭合当前值
            if (!trimmed.endsWith("}") && !trimmed.endsWith("]") && !trimmed.endsWith("\"")) {
                // 找到最后一个完整字段的结尾
                int lastComma = trimmed.lastIndexOf(',');
                int lastColon = trimmed.lastIndexOf(':');
                if (lastColon > lastComma) {
                    // 截断在某个字段的值中间，截断到最后一个逗号之后重新闭合
                    trimmed = trimmed.substring(0, lastComma > 0 ? lastComma : trimmed.length());
                }
            }
            fixed = new StringBuilder(trimmed);
            // 补全方括号
            for (int i = 0; i < bracketCount; i++) {
                fixed.append(']');
            }
            // 补全花括号
            for (int i = 0; i < braceCount; i++) {
                fixed.append('}');
            }
            return fixed.toString();
        }

        return json;
    }

    /**
     * JSON 解析失败时的重试机制
     *
     * <p>当首次 AI 返回的 JSON 无法解析时，重新调用原始 Prompt 请求 AI 重新生成。
     * 相比重发坏 JSON 让 AI 修正，直接重新生成的成功率更高且不会因内容过长导致 AI 返回空。
     *
     * @param request 原始请求参数
     * @return 重新生成的规划结果
     * @throws BusinessException 500 若重试后仍无法解析
     */
    private PlanResultVO retryGeneratePlan(GeneratePlanRequest request) {
        log.warn("首次 JSON 解析失败，触发重试...");
        String retryPrompt = buildPrompt(request);
        String retryContent;
        try {
            retryContent = chatClient.prompt()
                    .user(retryPrompt)
                    .call()
                    .content();
        } catch (Exception e) {
            log.error("重试调用 AI 失败: {}", e.getMessage(), e);
            throw new BusinessException(500, "AI 生成的规划格式异常，请重试");
        }

        if (retryContent == null || retryContent.isBlank()) {
            log.error("重试时 AI 返回内容为空");
            throw new BusinessException(500, "AI 生成的规划格式异常，请重试");
        }

        String jsonStr = extractJson(retryContent);
        log.info("重试返回的 JSON (前500字符): {}", jsonStr.length() > 500 ? jsonStr.substring(0, 500) + "..." : jsonStr);
        try {
            PlanResultVO result = JSON.parseObject(jsonStr, PlanResultVO.class,
                    Feature.IgnoreNotMatch,
                    Feature.InternFieldNames,
                    Feature.UseBigDecimal);
            if (result != null) {
                log.info("重试成功，JSON 解析通过");
                return result;
            }
        } catch (Exception e) {
            log.error("重试后 JSON 仍无法解析，内容前500字符: {}",
                    jsonStr.length() > 500 ? jsonStr.substring(0, 500) + "..." : jsonStr, e);
        }

        throw new BusinessException(500, "AI 生成的规划格式异常，请重试");
    }

    /**
     * 批量地理编码：将 mapPoints 中所有景点的 address 解析为经纬度并回填
     *
     * <p>解析失败不阻塞规划生成：未解析到的景点保持 lat/lng 为空，
     * 前端会回退到本地 geocode 或显示"位置解析失败"。坐标随 plan_content 入库，
     * 后续查询规划时前端可直接用坐标初始化地图，无需再次解析。
     *
     * @param result AI 生成的规划结果（会修改其 mapPoints 中的 lat/lng）
     */
    private void enrichCoordinates(PlanResultVO result) {
        if (result.getMapPoints() == null) {
            return;
        }

        // 收集所有去重地址（保持顺序），同一地址只请求一次
        List<String> addresses = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (PlanResultVO.MapPointVO mp : result.getMapPoints()) {
            if (mp.getAttractions() == null) continue;
            for (PlanResultVO.AttractionVO a : mp.getAttractions()) {
                if (a != null && a.getAddress() != null && !a.getAddress().isBlank()
                        && seen.add(a.getAddress().trim())) {
                    addresses.add(a.getAddress().trim());
                }
            }
        }
        if (addresses.isEmpty()) {
            return;
        }

        Map<String, AmapGeocodeService.GeoPoint> coords = amapGeocodeService.batchGeocode(addresses);
        if (coords.isEmpty()) {
            log.warn("[PlanService] 地理编码全部失败，本次规划不携带坐标");
            return;
        }

        for (PlanResultVO.MapPointVO mp : result.getMapPoints()) {
            if (mp.getAttractions() == null) continue;
            for (PlanResultVO.AttractionVO a : mp.getAttractions()) {
                if (a == null || a.getAddress() == null) continue;
                AmapGeocodeService.GeoPoint p = coords.get(a.getAddress().trim());
                if (p != null) {
                    a.setLng(p.getLng());
                    a.setLat(p.getLat());
                }
            }
        }
    }

    /**
     * 回填每日交通信息：生成结构化交通段（酒店往返 + 景点间换乘），写入 dailyItinerary
     *
     * <p>每个交通段包含：出发地、目的地、交通方式、路线详情、预计耗时、费用、注意事项，
     * 前端以规范表格形式呈现（transportSegments）。同时生成兼容文本 transport，
     * 供无 transportSegments 字段的历史数据/旧前端回退展示。
     *
     * <p>规则：
     * <ul>
     *   <li>段1：住宿酒店 → 当天第一个景点</li>
     *   <li>中间段：当天相邻景点之间</li>
     *   <li>末段：当天最后一个景点 → 住宿酒店</li>
     *   <li>酒店往返段：公交优先，失败时提示使用手机地图导航（酒店通常离景点较远，不步行兜底）</li>
     *   <li>景点间段：公交优先，无公交时步行兜底（延续原逻辑）</li>
     *   <li>单段失败不阻断整条规划：该段写入失败原因，其余段正常回填</li>
     *   <li>当天无实际住宿（如最后一天返程）时不查询酒店往返段</li>
     * </ul>
     *
     * <p>覆盖 AI 生成的 transport 字段，保证前端展示的交通信息为真实有效的路线数据。
     *
     * @param result AI 生成的规划结果（会覆盖 dailyItinerary 中每天的 transportSegments/transport 字段）
     */
    private void enrichTransport(PlanResultVO result) {
        if (result.getDailyItinerary() == null || result.getDailyItinerary().isEmpty()) {
            return;
        }
        for (PlanResultVO.ItineraryDayVO day : result.getDailyItinerary()) {
            List<PlanResultVO.ItineraryAttractionVO> attrs = day.getAttractions();
            if (attrs == null || attrs.isEmpty()) {
                continue;
            }

            // 1. 规范化住宿信息（补全市/区，推导酒店名称与地址）
            normalizeAccommodation(day);

            List<PlanResultVO.TransportSegmentVO> segments = new ArrayList<>();
            String hotelName = day.getHotelName();
            String hotelAddr = day.getHotelAddress();
            boolean hasHotel = hotelName != null && hotelAddr != null
                    && !hotelName.isBlank() && !hotelAddr.isBlank();

            PlanResultVO.ItineraryAttractionVO first = attrs.get(0);
            PlanResultVO.ItineraryAttractionVO last = attrs.get(attrs.size() - 1);

            // 2. 酒店 → 当天第一个景点
            if (hasHotel && hasAddr(first)) {
                segments.add(buildTransportSegment(hotelName, attrName(first, 1),
                        hotelAddr, first.getAddress(), true));
            }

            // 3. 景点间相邻段（公交优先 + 步行兜底）
            for (int i = 0; i < attrs.size() - 1; i++) {
                PlanResultVO.ItineraryAttractionVO from = attrs.get(i);
                PlanResultVO.ItineraryAttractionVO to = attrs.get(i + 1);
                if (!hasAddr(from) || !hasAddr(to)) {
                    segments.add(failSegment(attrName(from, i + 1), attrName(to, i + 2),
                            "地址缺失，无法查询真实路线"));
                    continue;
                }
                segments.add(buildTransportSegment(attrName(from, i + 1), attrName(to, i + 2),
                        from.getAddress(), to.getAddress(), false));
            }

            // 4. 当天最后一个景点 → 酒店
            if (hasHotel && hasAddr(last)) {
                segments.add(buildTransportSegment(attrName(last, attrs.size()),
                        hotelName, last.getAddress(), hotelAddr, true));
            }

            day.setTransportSegments(segments);
            // 兼容字符串：由结构化数据生成文本，保证旧前端/历史数据仍可展示
            day.setTransport(segmentsToText(segments));
        }
    }

    /**
     * 查询并构建单个交通段（表格的一行）
     *
     * @param fromHotel 是否为酒店出发/返回段（true 时公交失败不步行兜底，直接提示导航）
     */
    private PlanResultVO.TransportSegmentVO buildTransportSegment(
            String originName, String destName, String originAddr, String destAddr, boolean fromHotel) {
        AmapRouteService.RouteResult route = amapRouteService.route(
                originAddr, destAddr, AmapRouteService.MODE_TRANSIT);
        if (route != null && route.isSuccess()) {
            String notice = fromHotel
                    ? "建议预留充足时间，高峰时段注意拥堵"
                    : "建议提前确认换乘站点，预留等车时间";
            return new PlanResultVO.TransportSegmentVO(originName, destName, "公共交通",
                    route.getText(), route.getDuration(), route.getCost(), notice);
        }
        // 公交失败：酒店往返段直接提示导航
        if (fromHotel) {
            String reason = route != null && route.getText() != null ? route.getText() : "路线查询失败";
            return new PlanResultVO.TransportSegmentVO(originName, destName, "公共交通",
                    reason, null, null, "公交方案暂不可用，建议使用手机地图导航");
        }
        // 景点间段：步行兜底
        AmapRouteService.RouteResult walk = amapRouteService.route(
                originAddr, destAddr, AmapRouteService.MODE_WALKING);
        if (walk != null && walk.isSuccess()) {
            return new PlanResultVO.TransportSegmentVO(originName, destName, "步行",
                    walk.getText(), walk.getDuration(), walk.getCost(), "两景点距离较近，步行可达");
        }
        String reason = walk != null && walk.getText() != null ? walk.getText() : "路线查询失败";
        return new PlanResultVO.TransportSegmentVO(originName, destName, "公共交通",
                reason, null, null, "公交与步行方案均不可用，建议使用手机地图导航");
    }

    /**
     * 构建失败提示交通段（如地址缺失）
     */
    private PlanResultVO.TransportSegmentVO failSegment(String originName, String destName, String reason) {
        return new PlanResultVO.TransportSegmentVO(originName, destName, "—",
                reason, null, null, "建议使用手机地图导航");
    }

    /**
     * 将结构化交通段转换为人类可读文本（兼容旧前端/历史数据展示）
     */
    private String segmentsToText(List<PlanResultVO.TransportSegmentVO> segments) {
        if (segments == null || segments.isEmpty()) {
            return "【当日交通】暂无可用交通信息。";
        }
        StringBuilder sb = new StringBuilder("【当日交通】");
        for (PlanResultVO.TransportSegmentVO s : segments) {
            sb.append(s.getOrigin()).append(" → ").append(s.getDestination())
                    .append("（").append(s.getMode() == null ? "—" : s.getMode()).append("）：")
                    .append(s.getDetails());
            if (s.getDuration() != null && !s.getDuration().isBlank()) {
                sb.append("，").append(s.getDuration());
            }
            if (s.getCost() != null && !s.getCost().isBlank()) {
                sb.append("，费用").append(s.getCost());
            }
            if (s.getNotice() != null && !s.getNotice().isBlank()) {
                sb.append("；").append(s.getNotice());
            }
            sb.append("；");
        }
        return sb.toString();
    }

    /**
     * 规范化每日住宿信息
     *
     * <p>确保 accommodation 包含"市+区"两级行政区划（缺失时从当天景点地址提取补充），
     * 并推导 hotelName（酒店名称）与 hotelAddress（酒店完整地址）供交通表格与路线查询使用。
     * 当天无实际住宿（如"行程结束，返程回家"）时 hotelName/hotelAddress 置空。
     */
    private void normalizeAccommodation(PlanResultVO.ItineraryDayVO day) {
        String acc = day.getAccommodation();
        if (acc == null || acc.isBlank()) {
            day.setHotelName(null);
            day.setHotelAddress(null);
            return;
        }
        for (String kw : NO_STAY_KEYWORDS) {
            if (acc.contains(kw)) {
                day.setHotelName(null);
                day.setHotelAddress(null);
                return;
            }
        }
        String cleaned = acc.replace("继续入住", "").trim();
        // 基于去掉"继续入住"前缀后的文本构建规范格式，避免前缀残留在市/区之后
        String full = cleaned;
        // 缺少市名时，从当天景点地址提取补充（如"厦门市"）
        if (extractCityFromAddr(cleaned) == null) {
            String c = firstCityFromAttractions(day);
            if (c != null) {
                full = c + full;
            }
        }
        // 缺少区（县）名时，从当天景点地址提取并插入到"市"之后
        if (extractDistrictFromAddr(cleaned) == null) {
            String d = firstDistrictFromAttractions(day);
            if (d != null && !full.contains(d)) {
                int shi = full.indexOf("市");
                full = (shi != -1)
                        ? full.substring(0, shi + 1) + d + full.substring(shi + 1)
                        : d + full;
            }
        }
        day.setAccommodation(full);
        // 推导酒店名称：去掉"继续入住"前缀及"市+区"行政区划前缀后的剩余部分
        String name = stripRegionPrefix(full.replace("继续入住", "").trim());
        day.setHotelName(name.isBlank() ? "住宿酒店" : name);
        day.setHotelAddress(full);
    }

    /**
     * 去掉酒店名前的行政区划前缀，如"厦门市思明区环岛南路海景酒店" → "环岛南路海景酒店"
     */
    private String stripRegionPrefix(String s) {
        int shi = s.indexOf("市");
        if (shi != -1) {
            String afterCity = s.substring(shi + 1);
            int qu = afterCity.indexOf("区");
            if (qu != -1) {
                return afterCity.substring(qu + 1);
            }
            int xian = afterCity.indexOf("县");
            if (xian != -1) {
                return afterCity.substring(xian + 1);
            }
        }
        return s;
    }

    /**
     * 从"省+市+区+具体地点"格式地址中提取市名（含"市"字），如"广东省广州市天河区" → "广州市"
     */
    private String extractCityFromAddr(String addr) {
        if (addr == null || addr.isBlank()) {
            return null;
        }
        int sheng = addr.indexOf("省");
        int region = addr.indexOf("自治区");
        int start = 0;
        if (sheng != -1) {
            start = sheng + 1;
        } else if (region != -1) {
            start = region + 3;
        }
        int shi = addr.indexOf("市", start);
        return shi != -1 ? addr.substring(start, shi + 1) : null;
    }

    /**
     * 从地址中提取区（县）名（含"区/县"字），如"广东省广州市天河区" → "天河区"
     */
    private String extractDistrictFromAddr(String addr) {
        if (addr == null || addr.isBlank()) {
            return null;
        }
        int shi = addr.indexOf("市");
        int start = shi != -1 ? shi + 1 : 0;
        int qu = addr.indexOf("区", start);
        if (qu != -1) {
            return addr.substring(start, qu + 1);
        }
        int xian = addr.indexOf("县", start);
        if (xian != -1) {
            return addr.substring(start, xian + 1);
        }
        return null;
    }

    /** 从当天景点地址中提取第一个市名（景点地址已要求含省市区） */
    private String firstCityFromAttractions(PlanResultVO.ItineraryDayVO day) {
        if (day.getAttractions() == null) {
            return null;
        }
        for (PlanResultVO.ItineraryAttractionVO a : day.getAttractions()) {
            if (a != null && a.getAddress() != null) {
                String c = extractCityFromAddr(a.getAddress());
                if (c != null) {
                    return c;
                }
            }
        }
        return null;
    }

    /** 从当天景点地址中提取第一个区（县）名 */
    private String firstDistrictFromAttractions(PlanResultVO.ItineraryDayVO day) {
        if (day.getAttractions() == null) {
            return null;
        }
        for (PlanResultVO.ItineraryAttractionVO a : day.getAttractions()) {
            if (a != null && a.getAddress() != null) {
                String d = extractDistrictFromAddr(a.getAddress());
                if (d != null) {
                    return d;
                }
            }
        }
        return null;
    }

    /**
     * 餐饮兜底：AI 返回结构化 restaurants 但未生成 food 文本时，生成兼容字符串；
     * 仅返回旧版 food 字符串时保持原样（前端优先展示 restaurants，缺失时回退 food）。
     */
    private void backfillFood(PlanResultVO result) {
        if (result.getDailyItinerary() == null) {
            return;
        }
        for (PlanResultVO.ItineraryDayVO day : result.getDailyItinerary()) {
            List<PlanResultVO.RestaurantVO> list = day.getRestaurants();
            if (list == null || list.isEmpty()) {
                continue;
            }
            if (day.getFood() != null && !day.getFood().isBlank()) {
                continue;
            }
            StringBuilder sb = new StringBuilder();
            for (PlanResultVO.RestaurantVO r : list) {
                if (r == null || r.getName() == null || r.getName().isBlank()) {
                    continue;
                }
                sb.append(r.getName());
                if (r.getAvgPrice() != null && !r.getAvgPrice().isBlank()) {
                    sb.append("（人均").append(r.getAvgPrice()).append("）");
                }
                if (r.getRecommend() != null && !r.getRecommend().isBlank()) {
                    sb.append("，推荐：").append(r.getRecommend());
                }
                sb.append("；");
            }
            if (sb.length() > 0) {
                day.setFood(sb.toString());
            }
        }
    }

    private boolean isBlankAddr(String s) {
        return s == null || s.isBlank();
    }

    private boolean hasAddr(PlanResultVO.ItineraryAttractionVO a) {
        return a != null && a.getAddress() != null && !a.getAddress().isBlank();
    }

    private String attrName(PlanResultVO.ItineraryAttractionVO a, int idx) {
        return a != null && a.getName() != null && !a.getName().isBlank()
                ? a.getName() : "景点" + idx;
    }

    /**
     * 将 TravelPlan 实体的 plan_content JSON 反序列化为 PlanResultVO
     *
     * <p>同时补充 planId（数据库 ID）和 dateRange（若 AI 未返回）等字段。
     *
     * @param plan 数据库查询到的 TravelPlan 实体
     * @return PlanResultVO 完整的规划结果视图对象
     * @throws BusinessException 500 若 plan_content JSON 解析失败（数据损坏）
     */
    private PlanResultVO parsePlanContent(TravelPlan plan) {
        PlanResultVO result = JSON.parseObject(plan.getPlanContent(), PlanResultVO.class);
        if (result == null) {
            throw new BusinessException(500, "规划数据解析失败");
        }
        // 补充 planId（数据库自增 ID）
        result.setPlanId(String.valueOf(plan.getId()));
        // 确保 dateRange 存在（兜底：从 startDate/endDate 构建）
        if (result.getDateRange() == null) {
            result.setDateRange(plan.getStartDate().format(DATE_FMT) + " ~ " + plan.getEndDate().format(DATE_FMT));
        }
        return result;
    }

    /**
     * 将 TravelPlan 实体转换为历史列表视图对象
     *
     * <p>仅提取列表展示所需的精简字段，不包含完整的 plan_content。
     * 日期和时间字段格式化为前端友好的字符串格式。
     *
     * @param plan 数据库查询到的 TravelPlan 实体
     * @return PlanHistoryVO 历史规划列表项视图对象
     */
    private PlanHistoryVO toHistoryVO(TravelPlan plan) {
        PlanHistoryVO vo = new PlanHistoryVO();
        vo.setPlanId(String.valueOf(plan.getId()));
        vo.setTripTitle(plan.getTripTitle());
        vo.setCity(plan.getCity());
        vo.setStartDate(plan.getStartDate() != null ? plan.getStartDate().format(DATE_FMT) : null);
        vo.setEndDate(plan.getEndDate() != null ? plan.getEndDate().format(DATE_FMT) : null);
        vo.setTravelers(plan.getTravelers());
        vo.setBudget(plan.getBudget());
        vo.setCreatedAt(plan.getCreatedAt() != null ? plan.getCreatedAt().format(DATETIME_FMT) : null);
        return vo;
    }
}
