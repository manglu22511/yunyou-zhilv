package com.cykj.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 高德地图路径规划服务（服务端）
 *
 * <p>封装高德 Web 服务方向 API，支持四种出行方式：
 * <ul>
 *   <li><b>driving</b> 驾车：/v3/direction/driving</li>
 *   <li><b>transit</b> 公共交通：/v3/direction/transit/integrated 与 /v3/direction/transit/route</li>
 *   <li><b>walking</b> 步行：/v3/direction/walking</li>
 *   <li><b>bicycling</b> 骑行：/v3/direction/bicycling</li>
 * </ul>
 *
 * <p>容错设计（降低路径规划失败率）：
 * <ul>
 *   <li><b>地址清洗</b>：移除地址中的括号注释（如"（近地铁2号线）"）与多余空白，提升地理编码命中率</li>
 *   <li><b>坐标回退</b>：地理编码失败的地址直接以原文传给方向 API，由高德服务端二次解析</li>
 *   <li><b>公交接口降级</b>：集成方案 integrated 失败后自动降级到简单换乘方案 route</li>
 *   <li><b>请求重试</b>：偶发网络异常/限流时自动重试一次</li>
 *   <li><b>城市提取</b>：支持"省/直辖市/自治区"等行政区划格式，提取失败时回退到地理编码响应的 city 字段</li>
 * </ul>
 *
 * <p>返回 {@link RouteResult}：success 表示查询到有效路线，text 为人类可读的路线描述（失败时为失败原因）。
 * 供两类场景使用：
 * <ul>
 *   <li>Spring AI 工具（AmapRouteFunction）：聊天中大模型按用户指定模式查询路线</li>
 *   <li>旅行规划回填（PlanServiceImpl）：生成规划后逐段查询公交路线并回填每日交通信息</li>
 * </ul>
 *
 * <p>API 文档：https://lbs.amap.com/api/webservice/guide/api/direction
 *
 * @author 蔡子航
 */
@Slf4j
@Service
public class AmapRouteService {

    /** 高德 Web 服务密钥（与 amap.api-key 共用） */
    @Value("${amap.api-key:}")
    private String apiKey;

    /** 高德方向 API 基础地址（按模式拼接路径） */
    @Value("${amap.route-base-url:https://restapi.amap.com/v3/direction}")
    private String baseUrl;

    /** 高德地理编码接口地址（用于坐标转换与城市兜底解析） */
    @Value("${amap.geocode-base-url:https://restapi.amap.com/v3/geocode/geo}")
    private String geocodeBaseUrl;

    @Autowired
    private AmapGeocodeService amapGeocodeService;

    /** 出行方式常量 */
    public static final String MODE_DRIVING = "driving";
    public static final String MODE_TRANSIT = "transit";
    public static final String MODE_WALKING = "walking";
    public static final String MODE_BICYCLING = "bicycling";

    /**
     * 路线规划：按指定出行方式查询起点到终点的路线
     *
     * @param origin 起点（详细地址或地点名称）
     * @param dest   终点（详细地址或地点名称）
     * @param mode   出行方式：driving/transit/walking/bicycling，为空默认 transit
     * @return 路线查询结果；success=false 时 text 为失败原因描述
     */
    public RouteResult route(String origin, String dest, String mode) {
        if (isBlank(origin) || isBlank(dest)) {
            log.warn("[AmapRoute] 路线规划参数为空，调用失败。origin={}, dest={}, mode={}", origin, dest, mode);
            return RouteResult.fail("起点或终点不能为空", mode);
        }
        String o = cleanAddress(origin);
        String d = cleanAddress(dest);
        if (isBlank(o) || isBlank(d)) {
            log.warn("[AmapRoute] 地址清洗后为空，调用失败。原始origin={}, 原始dest={}, 清洗后origin={}, 清洗后dest={}",
                    origin, dest, o, d);
            return RouteResult.fail("起点或终点地址无效", mode);
        }
        String m = (mode == null || mode.isBlank()) ? MODE_TRANSIT : mode.trim().toLowerCase();
        switch (m) {
            case MODE_DRIVING:
                return planSimple(MODE_DRIVING, o, d, "驾车");
            case MODE_TRANSIT:
                return planTransit(o, d);
            case MODE_WALKING:
                return planSimple(MODE_WALKING, o, d, "步行");
            case MODE_BICYCLING:
                return planSimple(MODE_BICYCLING, o, d, "骑行");
            default:
                log.warn("[AmapRoute] 不支持的出行方式，调用失败。origin={}, dest={}, mode={}", origin, dest, mode);
                return RouteResult.fail("不支持的出行方式：" + mode
                        + "（支持 driving=驾车、transit=公共交通、walking=步行、bicycling=骑行）", m);
        }
    }

    // ========== 驾车 / 步行 / 骑行（接口结构与解析一致） ==========

    private RouteResult planSimple(String mode, String origin, String dest, String modeName) {
        String[] params = resolveCoordParams(origin, dest);
        try {
            URI uri = UriComponentsBuilder.fromUriString(baseUrl + "/" + mode)
                    .queryParam("key", apiKey)
                    .queryParam("origin", params[0])
                    .queryParam("destination", params[1])
                    .queryParam("output", "JSON")
                    .build()
                    .encode()
                    .toUri();
            log.debug("[AmapRoute] {}请求 URI: {}", modeName, uri);
            String resp = httpGet(uri);
            return parseSimple(resp, modeName, mode, origin, dest);
        } catch (Exception e) {
            log.error("[AmapRoute] {}路线查询HTTP异常，规划失败。起点={}, 终点={}, 模式={}, 错误={}",
                    modeName, origin, dest, mode, e.getMessage(), e);
            return RouteResult.fail(modeName + "路线查询失败", mode);
        }
    }

    /**
     * 解析驾车/步行/骑行响应（paths[0].distance / duration）
     */
    private RouteResult parseSimple(String resp, String modeName, String mode, String origin, String dest) {
        JSONObject json = null;
        try {
            json = JSON.parseObject(resp);
        } catch (Exception e) {
            log.warn("[AmapRoute] {}响应JSON解析失败，规划失败。起点={}, 终点={}, 模式={}, 响应前300字符={}",
                    modeName, origin, dest, mode, truncate(resp, 300), e);
            return RouteResult.fail(modeName + "路线查询失败：响应格式异常", mode);
        }
        if (json == null || !"1".equals(json.getString("status"))) {
            String info = json != null ? json.getString("info") : null;
            log.warn("[AmapRoute] {}接口返回失败，规划失败。起点={}, 终点={}, 模式={}, status={}, info={}, infocode={}, 响应前300字符={}",
                    modeName, origin, dest, mode,
                    json != null ? json.getString("status") : "null",
                    info,
                    json != null ? json.getString("infocode") : "null",
                    truncate(resp, 300));
            return RouteResult.fail(modeName + "路线查询失败" + (info != null ? "：" + info : ""), mode);
        }
        JSONObject route = json.getJSONObject("route");
        JSONArray paths = route == null ? null : route.getJSONArray("paths");
        if (paths == null || paths.isEmpty()) {
            log.warn("[AmapRoute] {}接口未返回路线数据，规划失败。起点={}, 终点={}, 模式={}, 响应前300字符={}",
                    modeName, origin, dest, mode, truncate(resp, 300));
            return RouteResult.fail("未查询到" + modeName + "路线", mode);
        }
        JSONObject p = paths.getJSONObject(0);
        // 预计耗时（表格列使用）
        String duration = p.getString("duration") != null ? "约" + toMinutes(p.getString("duration")) : null;
        // 费用（表格列使用）：驾车取过路费，步行/骑行为 0
        String cost;
        if (MODE_DRIVING.equals(mode)) {
            String tolls = p.getString("tolls");
            cost = (tolls != null && !tolls.isBlank() && !"0".equals(tolls)) ? tolls + "元" : "0元";
        } else {
            cost = "0元";
        }
        String text = modeName + "约" + formatDistance(p.getString("distance"))
                + (duration != null ? "，" + duration : "");
        return RouteResult.ok(text, mode, duration, cost);
    }

    // ========== 公共交通 ==========

    private RouteResult planTransit(String origin, String dest) {
        String city = extractCity(origin);
        if (city == null) {
            city = resolveCity(origin);
        }
        String cityd = extractCity(dest);
        if (cityd == null) {
            cityd = resolveCity(dest);
        }
        if (city == null || cityd == null) {
            log.warn("[AmapRoute] 公交规划失败：无法确定城市。起点={}, 终点={}, 起点城市提取结果={}, 终点城市提取结果={}",
                    origin, dest, city, cityd);
            return RouteResult.fail("无法确定起点或终点所在城市，公共交通方案查询失败", MODE_TRANSIT);
        }
        log.debug("[AmapRoute] 公交规划参数：起点={}, 终点={}, 起点城市={}, 终点城市={}", origin, dest, city, cityd);

        // 降级链：集成方案（含地铁、数据全）→ 简单换乘方案 → 调用方步行兜底
        RouteResult integrated = queryTransitApi("/transit/integrated", origin, dest, city, cityd);
        if (integrated.isSuccess()) {
            return integrated;
        }
        log.warn("[AmapRoute] 集成公交方案不可用，降级查询简单换乘方案。起点={}, 终点={}, 集成失败原因={}",
                origin, dest, integrated.getText());
        RouteResult simple = queryTransitApi("/transit/route", origin, dest, city, cityd);
        if (simple.isSuccess()) {
            return simple;
        }
        log.warn("[AmapRoute] 公交路线最终失败（集成+简单换乘均不可用）。起点={}, 终点={}, 集成失败原因={}, 简单换乘失败原因={}",
                origin, dest, integrated.getText(), simple.getText());
        // 两者均失败时返回集成方案的失败原因（更常见、更明确）
        return integrated;
    }

    /**
     * 调用公交方向 API（integrated 或 route）
     */
    private RouteResult queryTransitApi(String path, String origin, String dest, String city, String cityd) {
        String[] params = resolveCoordParams(origin, dest);
        try {
            URI uri = UriComponentsBuilder.fromUriString(baseUrl + path)
                    .queryParam("key", apiKey)
                    .queryParam("origin", params[0])
                    .queryParam("destination", params[1])
                    .queryParam("city", city)
                    .queryParam("cityd", cityd)
                    .queryParam("output", "JSON")
                    .build()
                    .encode()
                    .toUri();
            log.debug("[AmapRoute] 公交请求 URI: {}", uri);
            String resp = httpGet(uri);
            return parseTransit(resp, origin, dest, city, cityd);
        } catch (Exception e) {
            log.error("[AmapRoute] 公交路线查询HTTP异常，规划失败。接口={}, 起点={}, 终点={}, 起点城市={}, 终点城市={}, 错误={}",
                    path, origin, dest, city, cityd, e.getMessage(), e);
            return RouteResult.fail("公共交通路线查询失败", MODE_TRANSIT);
        }
    }

    /**
     * 解析公交响应，取第一个（推荐）换乘方案
     *
     * <p>响应结构：route.transits[0] 含 duration/distance/cost/walking_distance/segments；
     * segments[i] 含 walking（步行段）与 bus（公交段，buslines[0] 为乘坐线路）。
     */
    private RouteResult parseTransit(String resp, String origin, String dest, String city, String cityd) {
        JSONObject json = null;
        try {
            json = JSON.parseObject(resp);
        } catch (Exception e) {
            log.warn("[AmapRoute] 公交响应JSON解析失败，规划失败。起点={}, 终点={}, 城市={}/{}, 响应前300字符={}",
                    origin, dest, city, cityd, truncate(resp, 300), e);
            return RouteResult.fail("公共交通方案查询失败：响应格式异常", MODE_TRANSIT);
        }
        if (json == null || !"1".equals(json.getString("status"))) {
            String info = json != null ? json.getString("info") : null;
            log.warn("[AmapRoute] 公交接口返回失败，规划失败。起点={}, 终点={}, 城市={}/{}, status={}, info={}, infocode={}, 响应前300字符={}",
                    origin, dest, city, cityd,
                    json != null ? json.getString("status") : "null",
                    info,
                    json != null ? json.getString("infocode") : "null",
                    truncate(resp, 300));
            return RouteResult.fail("公共交通方案查询失败" + (info != null ? "：" + info : ""), MODE_TRANSIT);
        }
        JSONObject route = json.getJSONObject("route");
        JSONArray transits = route == null ? null : route.getJSONArray("transits");
        if (transits == null || transits.isEmpty()) {
            // 无公交方案（如距离过近、小城市公交数据不全），由调用方触发步行兜底
            log.warn("[AmapRoute] 公交接口未返回换乘方案，规划失败。起点={}, 终点={}, 城市={}/{}, 响应前300字符={}",
                    origin, dest, city, cityd, truncate(resp, 300));
            return RouteResult.fail("未查询到公共交通方案", MODE_TRANSIT);
        }

        JSONObject t = transits.getJSONObject(0);
        // 预计耗时（表格列使用）
        String minutesText = toMinutes(t.getString("duration"));
        String durationText = "约" + minutesText;
        // 费用（表格列使用）：公交票价
        String costRaw = t.getString("cost");
        String costText = (costRaw != null && !costRaw.isBlank() && !"0".equals(costRaw)) ? costRaw + "元" : "0元";
        StringBuilder sb = new StringBuilder("公交约");
        sb.append(minutesText).append("分钟");
        if (t.getString("distance") != null) {
            sb.append("，全程约").append(formatDistance(t.getString("distance")));
        }
        if (costRaw != null && !costRaw.isBlank() && !"0".equals(costRaw)) {
            sb.append("，票价").append(costRaw).append("元");
        }
        String walkDist = t.getString("walking_distance");
        if (walkDist != null && !walkDist.isBlank()) {
            sb.append("，总步行约").append(walkDist).append("米");
        }
        sb.append("。换乘：");

        JSONArray segments = t.getJSONArray("segments");
        if (segments == null || segments.isEmpty()) {
            sb.append("未提供换乘详情");
        } else {
            List<String> steps = new ArrayList<>();
            for (int i = 0; i < segments.size(); i++) {
                JSONObject seg = segments.getJSONObject(i);
                JSONObject walking = seg.getJSONObject("walking");
                JSONObject bus = seg.getJSONObject("bus");
                if (walking != null && walking.getString("distance") != null) {
                    steps.add("步行" + walking.getString("distance") + "米");
                }
                if (bus != null) {
                    JSONArray buslines = bus.getJSONArray("buslines");
                    if (buslines != null && !buslines.isEmpty()) {
                        JSONObject line = buslines.getJSONObject(0);
                        StringBuilder b = new StringBuilder("乘坐");
                        b.append(line.getString("name") == null ? "公交" : line.getString("name"));
                        String via = line.getString("via_num");
                        if (via != null && !via.isBlank()) {
                            b.append(" ").append(via).append("站");
                        }
                        JSONObject arr = line.getJSONObject("arrival_stop");
                        if (arr != null && arr.getString("name") != null) {
                            b.append(" 至").append(arr.getString("name"));
                        }
                        steps.add(b.toString());
                    } else {
                        steps.add("换乘公交");
                    }
                }
            }
            sb.append(String.join(" → ", steps));
        }
        return RouteResult.ok(sb.toString(), MODE_TRANSIT, durationText, costText);
    }

    // ========== 内部工具方法 ==========

    /**
     * 清洗地址：移除括号注释内容（如"（近地铁2号线）"）与所有空白，提升地理编码命中率
     */
    private String cleanAddress(String address) {
        if (address == null) {
            return null;
        }
        String s = address.trim();
        s = s.replaceAll("（[^（）]*）", "").replaceAll("\\([^()]*\\)", "");
        s = s.replaceAll("\\s+", "");
        return s;
    }

    /**
     * 地理编码起点与终点地址，转为"经度,纬度"参数
     * <p>任一地址地理编码失败时，以清洗后的原地址文本回退给方向 API，由高德服务端二次解析。
     *
     * @return [originParam, destParam]
     */
    private String[] resolveCoordParams(String origin, String dest) {
        Map<String, AmapGeocodeService.GeoPoint> coords = amapGeocodeService.batchGeocode(List.of(origin, dest));
        AmapGeocodeService.GeoPoint o = coords == null ? null : coords.get(origin);
        AmapGeocodeService.GeoPoint d = coords == null ? null : coords.get(dest);
        if (o == null) {
            log.warn("[AmapRoute] 起点地理编码失败，回退用原地址请求方向接口。地址={}", origin);
        }
        if (d == null) {
            log.warn("[AmapRoute] 终点地理编码失败，回退用原地址请求方向接口。地址={}", dest);
        }
        String originParam = o != null ? o.getLng() + "," + o.getLat() : origin;
        String destParam = d != null ? d.getLng() + "," + d.getLat() : dest;
        return new String[]{originParam, destParam};
    }

    /**
     * 从"省+市+区+具体地点"格式的地址中提取市名
     *
     * <p>示例："广东省广州市天河区珠江新城" → "广州市"；"北京市朝阳区" → "北京市"；
     * "内蒙古自治区呼和浩特市新城区" → "呼和浩特市"。提取失败返回 null。
     */
    private String extractCity(String address) {
        if (address == null || address.isBlank()) {
            return null;
        }
        int sheng = address.indexOf("省");
        int region = address.indexOf("自治区");
        int start = 0;
        if (sheng != -1) {
            start = sheng + 1;
        } else if (region != -1) {
            start = region + 3; // 跳过"自治区"三个字
        }
        int shi = address.indexOf("市", start);
        if (shi != -1) {
            return address.substring(start, shi + 1);
        }
        return null;
    }

    /**
     * 通过地理编码接口解析地址所在城市（extractCity 失败的兜底，如 POI 名称）
     * 额外发起一次 geocode 请求，仅在城市无法从地址提取时调用。
     */
    private String resolveCity(String address) {
        try {
            URI uri = UriComponentsBuilder.fromUriString(geocodeBaseUrl)
                    .queryParam("key", apiKey)
                    .queryParam("address", address)
                    .queryParam("output", "JSON")
                    .build()
                    .encode()
                    .toUri();
            String resp = httpGet(uri);
            if (resp == null) {
                return null;
            }
            JSONObject json = JSON.parseObject(resp);
            if (json == null || !"1".equals(json.getString("status"))) {
                return null;
            }
            JSONArray geocodes = json.getJSONArray("geocodes");
            if (geocodes == null || geocodes.isEmpty()) {
                return null;
            }
            JSONObject g = geocodes.getJSONObject(0);
            String city = parseCityField(g.get("city"));
            if (city == null || city.isBlank()) {
                city = g.getString("district");
            }
            return (city == null || city.isBlank()) ? null : city;
        } catch (Exception e) {
            log.warn("[AmapRoute] 地理编码解析城市失败。地址={}, 错误={}", address, e.getMessage(), e);
            return null;
        }
    }

    /**
     * 高德 geocodes[].city 字段可能是字符串，也可能是空数组（县级城市）
     */
    private String parseCityField(Object cityObj) {
        if (cityObj == null) {
            return null;
        }
        if (cityObj instanceof String) {
            return (String) cityObj;
        }
        if (cityObj instanceof JSONArray) {
            JSONArray arr = (JSONArray) cityObj;
            return arr.isEmpty() ? null : arr.getString(0);
        }
        return null;
    }

    /**
     * 发起 GET 请求；偶发网络异常/限流时自动重试一次
     */
    private String httpGet(URI uri) {
        RestTemplate restTemplate = new RestTemplate();
        try {
            return restTemplate.getForObject(uri, String.class);
        } catch (Exception first) {
            log.warn("[AmapRoute] 高德请求首次异常，自动重试一次。URI={}, 错误={}", uri, first.getMessage());
            return restTemplate.getForObject(uri, String.class);
        }
    }

    /**
     * 距离格式化：米 → "850米" 或 "3.2公里"
     */
    private String formatDistance(String meters) {
        if (meters == null || meters.isBlank()) {
            return "距离未知";
        }
        try {
            double m = Double.parseDouble(meters);
            if (m < 1000) {
                return Math.round(m) + "米";
            }
            return String.format("%.1f公里", m / 1000.0);
        } catch (NumberFormatException e) {
            return meters + "米";
        }
    }

    /**
     * 耗时格式化：秒 → "25分钟" 或 "1小时20分"（向上取整到分钟）
     */
    private String toMinutes(String seconds) {
        if (seconds == null || seconds.isBlank()) {
            return "耗时未知";
        }
        try {
            long total = (Long.parseLong(seconds) + 59) / 60;
            if (total < 60) {
                return total + "分钟";
            }
            return total / 60 + "小时" + (total % 60 == 0 ? "" : (total % 60) + "分");
        } catch (NumberFormatException e) {
            return seconds + "秒";
        }
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    /**
     * 截断长字符串用于日志打印（避免日志过长）
     */
    private String truncate(String s, int max) {
        if (s == null) {
            return "null";
        }
        return s.length() > max ? s.substring(0, max) + "..." : s;
    }

    /**
     * 路线查询结果
     */
    @Getter
    public static class RouteResult {
        /** 是否查询到有效路线 */
        private final boolean success;
        /** 人类可读的路线描述（success=false 时为失败原因） */
        private final String text;
        /** 本次查询的出行方式 */
        private final String mode;
        /** 预计耗时（表格列使用），示例："约25分钟" */
        private final String duration;
        /** 费用（表格列使用），示例："2元" / "0元" */
        private final String cost;

        private RouteResult(boolean success, String text, String mode, String duration, String cost) {
            this.success = success;
            this.text = text;
            this.mode = mode;
            this.duration = duration;
            this.cost = cost;
        }

        public static RouteResult ok(String text, String mode) {
            return new RouteResult(true, text, mode, null, null);
        }

        public static RouteResult ok(String text, String mode, String duration, String cost) {
            return new RouteResult(true, text, mode, duration, cost);
        }

        public static RouteResult fail(String text, String mode) {
            return new RouteResult(false, text, mode, null, null);
        }
    }
}
