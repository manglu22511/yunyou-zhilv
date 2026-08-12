package com.cykj.function;

import com.cykj.service.AmapRouteService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 高德地图路径规划工具（Spring AI Tool）
 *
 * <p>供聊天大模型调用：当用户询问"怎么去""路线怎么走""从A到B怎么坐车"等出行问题时，
 * 大模型可调用本工具获取两个地点之间的真实路线方案（驾车/公共交通/步行/骑行）。
 *
 * <p>内部委托 {@link AmapRouteService} 调用高德方向 API，起点终点支持详细地址或地点名称，
 * 无需用户登录信息，不依赖 ToolContext。
 *
 * <p>由 ChatServiceImpl 通过 .tools(weatherFunction, planQueryFunction, amapRouteFunction)
 * 注册到 ChatClient。
 *
 * @see AmapRouteService
 * @see com.cykj.service.impl.ChatServiceImpl
 */
@Slf4j
@Component
public class AmapRouteFunction {

    @Autowired
    private AmapRouteService amapRouteService;

    /**
     * 查询两个地点之间的出行路线（驾车/公共交通/步行/骑行）
     *
     * @param origin      起点：地点名称或详细地址，例如"厦门大学"、"厦门市思明区环岛路白城沙滩"
     * @param destination 终点：地点名称或详细地址，例如"厦门市思明区鼓浪屿"、"厦门市思明区龙头路"
     * @param mode        出行方式：driving=驾车、transit=公共交通、walking=步行、bicycling=骑行，默认 transit
     * @return 人类可读的路线描述（含距离、耗时、换乘方案）；失败时返回失败原因
     */
    @Tool(description = "查询两个地点之间的出行路线规划，支持驾车、公共交通（公交/地铁）、步行、骑行四种方式。"
            + "当用户询问'怎么去''路线怎么走''从A到B怎么坐车''两点间距离或耗时'等出行问题时调用。"
            + "mode 参数取值：driving=驾车、transit=公共交通、walking=步行、bicycling=骑行，默认 transit。"
            + "起点和终点建议传详细地址或含城市名的地点名称（如'厦门市思明区环岛路'或'厦门大学'），便于准确定位。")
    public String planRoute(
            @ToolParam(description = "起点：地点名称或详细地址，例如'厦门大学'、'厦门市思明区环岛路白城沙滩'", required = true) String origin,
            @ToolParam(description = "终点：地点名称或详细地址，例如'厦门市思明区鼓浪屿'、'厦门市思明区龙头路'", required = true) String destination,
            @ToolParam(description = "出行方式：driving=驾车、transit=公共交通、walking=步行、bicycling=骑行，默认 transit", required = false) String mode) {
        log.info("[Tool Calling] 调用路线规划工具：起点={}, 终点={}, 模式={}", origin, destination, mode);

        AmapRouteService.RouteResult result = amapRouteService.route(origin, destination, mode);
        if (result == null) {
            return "路线规划失败，请稍后重试。";
        }
        if (!result.isSuccess()) {
            return "路线规划失败：" + result.getText() + "。请核实起点和终点是否准确。";
        }
        return result.getText();
    }
}
