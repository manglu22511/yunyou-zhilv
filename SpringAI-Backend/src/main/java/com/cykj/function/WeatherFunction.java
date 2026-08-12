package com.cykj.function;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;

/**
 * 天气查询工具（高德地图 API）
 *
 * <p>使用高德地图天气 API 查询指定城市的天气信息，支持实时天气和未来天气预报。
 * 高德天气 API 免费版每日限额 30 万次，并发上限 200 QPS。
 *
 * <p>工具参数：
 * <ul>
 *   <li><b>cityName</b>：城市名称或 adcode，例如：北京、上海、杭州、440100（广州市 adcode）</li>
 *   <li><b>extensions</b>：查询类型，"base"=实时天气，"all"=未来4天预报，默认 "all"</li>
 * </ul>
 *
 * <p>API 文档：https://lbs.amap.com/api/webservice/guide/api/weatherinfo
 *
 * @author 蔡子航
 * @since 2026-08-06 重写为高德地图 API
 */
@Slf4j
@Component
public class WeatherFunction {

    /**
     * 高德地图 API 密钥
     */
    @Value("${weather.api-key}")
    private String apiKey;

    /**
     * 高德地图天气 API 基础 URL
     */
    @Value("${weather.base-url}")
    private String baseUrl;

    /**
     * 查询指定城市的天气信息（高德地图 API）
     *
     * <p>调用高德地图天气查询接口，返回指定城市的实时天气或未来天气预报。
     * 如果用户没有明确说要查未来几天的天气，默认使用 "all" 返回预报数据；
     * 如果用户只问"今天天气怎么样"，使用 "base" 返回实时天气。
     *
     * @param cityName   城市名称（如：北京、上海）或 adcode（如：440100），必填
     * @param extensions 查询类型："base"=实时天气 / "all"=未来4天预报，默认 "all"
     * @return 格式化后的天气信息字符串，便于大模型直接解读
     */
    @Tool(description = "查询指定城市的天气信息，包括温度、天气状况、风向风力、湿度等。"
            + "如果用户询问未来几天天气，请传 extensions='all'；如果只问今天天气，请传 extensions='base'；"
            + "如果用户未明确指定，默认传 extensions='all'。")
    public String getWeather(
            @ToolParam(description = "城市名称，例如：北京、上海、杭州、广州", required = true) String cityName,
            @ToolParam(description = "查询类型：base=实时天气，all=未来4天预报，默认all", required = false) String extensions) {
        if (cityName == null || cityName.trim().isEmpty()) {
            log.warn("[Tool Calling] 天气查询失败：城市名不能为空");
            return "天气查询失败：城市名不能为空，请提供有效的城市名称。";
        }

        String ext = (extensions == null || extensions.trim().isEmpty()) ? "all" : extensions.trim();

        try {
            URI uri = UriComponentsBuilder.fromUriString(baseUrl)
                    .queryParam("key", apiKey)
                    .queryParam("city", cityName.trim())
                    .queryParam("extensions", ext)
                    .queryParam("output", "JSON")
                    .build()
                    .encode()
                    .toUri();

            log.info("[Tool Calling] 调用高德天气查询：城市={}, 类型={}", cityName, ext);
            log.debug("[Tool Calling] 请求 URI: {}", uri);
            log.info("请求 URI: {}", uri);

            RestTemplate restTemplate = new RestTemplate();
            String response = restTemplate.getForObject(uri, String.class);

            if (response == null || response.isEmpty()) {
                log.warn("[Tool Calling] 高德天气 API 返回空响应");
                return "天气查询失败：API 返回空响应，请稍后重试。";
            }

            return formatWeatherResult(response, ext);
        } catch (Exception e) {
            log.error("[Tool Calling] 天气查询异常：{}", e.getMessage(), e);
            return "天气查询失败：" + e.getMessage() + "，请稍后重试。";
        }
    }

    /**
     * 将高德天气 API 返回的 JSON 格式化为人类可读的文本
     *
     * <p>高德 API 返回结构：
     * <pre>{@code
     * {
     *   "status": "1",
     *   "count": "1",
     *   "info": "OK",
     *   "infocode": "10000",
     *   "lives/forecasts": [{ ... }]
     * }
     * }</pre>
     *
     * @param response   高德 API 原始 JSON 响应
     * @param extensions 查询类型（base/all），决定解析 lives 还是 forecasts
     * @return 格式化后的天气文本
     */
    private String formatWeatherResult(String response, String extensions) {
        try {
            JSONObject json = JSON.parseObject(response);

            String status = json.getString("status");
            String info = json.getString("info");

            if (!"1".equals(status)) {
                log.warn("[Tool Calling] 高德天气 API 返回错误状态：status={}, info={}", status, info);
                return "天气查询失败：" + (info != null ? info : "未知错误") + "。请检查城市名称是否正确。";
            }

            if ("base".equals(extensions)) {
                return formatLiveWeather(json);
            } else {
                return formatForecastWeather(json);
            }
        } catch (Exception e) {
            log.error("[Tool Calling] 天气结果解析失败：{}", e.getMessage(), e);
            return "天气数据解析失败，原始响应：" + response;
        }
    }

    /**
     * 格式化实时天气（extensions=base）
     */
    private String formatLiveWeather(JSONObject json) {
        JSONArray lives = json.getJSONArray("lives");
        if (lives == null || lives.isEmpty()) {
            return "未查询到该城市的实时天气数据。";
        }

        JSONObject live = lives.getJSONObject(0);
        StringBuilder sb = new StringBuilder();
        sb.append("【").append(live.getString("city")).append("实时天气】\n");
        sb.append("- 天气状况：").append(live.getString("weather")).append("\n");
        sb.append("- 温度：").append(live.getString("temperature")).append("℃\n");
        sb.append("- 风向：").append(live.getString("winddirection")).append("\n");
        sb.append("- 风力：").append(live.getString("windpower")).append("级\n");
        sb.append("- 湿度：").append(live.getString("humidity")).append("%\n");
        sb.append("- 数据发布时间：").append(live.getString("reporttime"));

        return sb.toString();
    }

    /**
     * 格式化天气预报（extensions=all）
     */
    private String formatForecastWeather(JSONObject json) {
        JSONArray forecasts = json.getJSONArray("forecasts");
        if (forecasts == null || forecasts.isEmpty()) {
            return "未查询到该城市的天气预报数据。";
        }

        JSONObject forecast = forecasts.getJSONObject(0);
        JSONArray casts = forecast.getJSONArray("casts");
        if (casts == null || casts.isEmpty()) {
            return "未查询到该城市的天气预报详情。";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("【").append(forecast.getString("city")).append("天气预报】\n");
        sb.append("（数据来源：").append(forecast.getString("reporttime")).append("发布）\n");

        for (int i = 0; i < casts.size(); i++) {
            JSONObject cast = casts.getJSONObject(i);
            sb.append("\n").append(cast.getString("date")).append("（")
                    .append(cast.getString("week")).append("）：\n");
            sb.append("  - 天气：").append(cast.getString("dayweather"))
                    .append("转").append(cast.getString("nightweather")).append("\n");
            sb.append("  - 温度：").append(cast.getString("nighttemp")).append("℃ ~ ")
                    .append(cast.getString("daytemp")).append("℃\n");
            sb.append("  - 风向：").append(cast.getString("daywind")).append(" ")
                    .append(cast.getString("daypower")).append("级\n");
            sb.append("  - 夜间风向：").append(cast.getString("nightwind")).append(" ")
                    .append(cast.getString("nightpower")).append("级");
        }

        sb.append("\n\n请基于以上天气信息，结合用户需求给出旅行建议。");
        return sb.toString();
    }

}
