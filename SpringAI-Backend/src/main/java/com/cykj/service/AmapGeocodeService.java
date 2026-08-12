package com.cykj.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 高德地图地理编码服务（服务端）
 *
 * <p>将"地址 → 经纬度"的解析从前端搬到后端，解决前端每张景点小地图
 * 都要调用 AMap.Geocoder 逐个解析导致的并发请求过多、浏览器卡顿问题。
 *
 * <p>调用高德 Web 服务 REST API（geocode/geo），支持 batch 批量模式：
 * 一次请求最多解析 50 个地址（用 "|" 分隔），响应按输入顺序返回。
 *
 * <p>设计要点：
 * <ul>
 *   <li>使用与天气接口相同的高德 Web 服务 key（amap.api-key），可与 Web 端 JS key 并存</li>
 *   <li>解析失败不抛异常，返回空结果，由调用方降级处理（前端回退到本地 geocode）</li>
 *   <li>结果按原地址去重缓存于 Map 中，同一规划内重复地址只请求一次</li>
 * </ul>
 *
 * <p>API 文档：https://lbs.amap.com/api/webservice/guide/api/georegeo
 *
 * @author 蔡子航
 */
@Slf4j
@Service
public class AmapGeocodeService {

    /** 高德 Web 服务密钥（与 weather.api-key 同类型，可共用） */
    @Value("${amap.api-key:}")
    private String apiKey;

    /** 高德地理编码接口地址 */
    @Value("${amap.geocode-base-url:https://restapi.amap.com/v3/geocode/geo}")
    private String baseUrl;

    /** 高德 batch 模式单次请求最大地址数 */
    private static final int BATCH_SIZE = 50;

    /**
     * 批量地理编码：地址 → 经纬度
     *
     * @param addresses 待解析的地址列表（自动去重、忽略空值）
     * @return key=去重后的原地址，value=经纬度；解析失败或未配置 key 时返回空 Map
     */
    public Map<String, GeoPoint> batchGeocode(List<String> addresses) {
        if (apiKey == null || apiKey.isBlank()) {
            log.warn("[AmapGeocode] 未配置 amap.api-key，跳过地理编码");
            return Collections.emptyMap();
        }
        if (addresses == null || addresses.isEmpty()) {
            return Collections.emptyMap();
        }

        // 去重（保持顺序），避免同一规划内重复地址多次请求
        List<String> unique = addresses.stream()
                .filter(a -> a != null && !a.isBlank())
                .map(String::trim)
                .distinct()
                .collect(Collectors.toList());
        if (unique.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<String, GeoPoint> result = new HashMap<>();
        RestTemplate restTemplate = new RestTemplate();

        // 按 BATCH_SIZE 分批请求
        for (int i = 0; i < unique.size(); i += BATCH_SIZE) {
            List<String> chunk = unique.subList(i, Math.min(i + BATCH_SIZE, unique.size()));
            try {
                URI uri = UriComponentsBuilder.fromUriString(baseUrl)
                        .queryParam("key", apiKey)
                        .queryParam("address", String.join("|", chunk))
                        .queryParam("batch", "true")
                        .queryParam("output", "JSON")
                        .build()
                        .encode()
                        .toUri();
                String response = restTemplate.getForObject(uri, String.class);
                parseAndFill(response, chunk, result);
            } catch (Exception e) {
                log.error("[AmapGeocode] 第 {} 批地址解析异常: {}", i / BATCH_SIZE + 1, e.getMessage());
            }
        }

        log.info("[AmapGeocode] 地址解析完成：成功 {} / {} 个", result.size(), unique.size());
        return result;
    }

    /**
     * 解析高德 geocode/geo 的 batch 响应，按输入顺序将经纬度回填到 result
     *
     * <p>高德响应结构：
     * <pre>{@code
     * {
     *   "status": "1",
     *   "count": "2",
     *   "geocodes": [{ "location": "116.481488,39.990464", ... }, { ... }]
     * }
     * }</pre>
     * 失败项可能为 {}（无 location 字段），直接跳过。
     */
    private void parseAndFill(String response, List<String> chunk, Map<String, GeoPoint> result) {
        if (response == null || response.isBlank()) {
            return;
        }
        JSONObject json = JSON.parseObject(response);
        if (json == null || !"1".equals(json.getString("status"))) {
            log.warn("[AmapGeocode] 高德返回异常状态，响应前200字符: {}",
                    response.length() > 200 ? response.substring(0, 200) : response);
            return;
        }
        JSONArray geocodes = json.getJSONArray("geocodes");
        if (geocodes == null) {
            return;
        }
        int size = Math.min(chunk.size(), geocodes.size());
        for (int i = 0; i < size; i++) {
            JSONObject geo = geocodes.getJSONObject(i);
            String location = geo == null ? null : geo.getString("location");
            if (location == null || location.isBlank()) {
                continue;
            }
            String[] parts = location.split(",");
            if (parts.length != 2) {
                continue;
            }
            try {
                result.put(chunk.get(i), new GeoPoint(
                        Double.parseDouble(parts[0]),
                        Double.parseDouble(parts[1])));
            } catch (NumberFormatException ignored) {
                log.debug("[AmapGeocode] 非法坐标格式: {}", location);
            }
        }
    }

    /**
     * 经纬度值对象
     */
    @Data
    public static class GeoPoint {
        /** 经度 */
        private final double lng;
        /** 纬度 */
        private final double lat;

        public GeoPoint(double lng, double lat) {
            this.lng = lng;
            this.lat = lat;
        }
    }
}
