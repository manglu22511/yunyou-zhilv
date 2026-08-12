package com.cykj.controller;

import com.cykj.common.Result;
import com.cykj.dto.GeneratePlanRequest;
import com.cykj.dto.PlanExportVO;
import com.cykj.dto.PlanHistoryVO;
import com.cykj.dto.PlanResultVO;
import com.cykj.service.PlanExportService;
import com.cykj.service.PlanService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 旅行规划控制器
 *
 * <p>提供旅行规划模块的 RESTful API，包括：
 * <ul>
 *   <li>POST /plan/generate — 生成旅行规划（AI 调用 + 持久化）</li>
 *   <li>GET  /plan/history — 获取当前用户的历史规划列表</li>
 *   <li>GET  /plan/result/{planId} — 获取指定规划的完整详情</li>
 *   <li>GET  /plan/result/latest — 获取当前用户最新一条规划</li>
 * </ul>
 *
 * <p>所有接口均需登录（由 LoginInterceptor 拦截校验），返回统一响应体 Result&lt;T&gt;。
 *
 * @see PlanService
 */
@RestController
@RequestMapping("/plan")
public class PlanController {

    @Autowired
    private PlanService planService;

    @Autowired
    private PlanExportService planExportService;

    /**
     * 生成旅行规划
     *
     * <p>接收用户旅行偏好参数，调用 AI 大模型生成结构化规划并持久化。
     * 请求参数通过 @Valid 进行 Jakarta Validation 校验。
     *
     * @param request 旅行规划请求参数（含城市、日期、人数、偏好等校验规则）
     * @return Result&lt;PlanResultVO&gt; 包含完整规划结果（行程概览、预算、每日花费、地图点位、每日行程）
     */
    @PostMapping("/generate")
    public Result<PlanResultVO> generatePlan(@Valid @RequestBody GeneratePlanRequest request) {
        return Result.success(planService.generatePlan(request));
    }

    /**
     * 获取历史规划列表
     *
     * <p>返回当前用户所有规划记录的精简视图，按创建时间倒序排列。
     * 用于用户中心页面的历史规划列表展示。
     *
     * @return Result&lt;List&lt;PlanHistoryVO&gt;&gt; 历史规划列表
     */
    @GetMapping("/history")
    public Result<List<PlanHistoryVO>> getHistory() {
        return Result.success(planService.getHistory());
    }

    /**
     * 导出指定规划的行程单
     *
     * <p>按指定格式（pdf / md）生成规范、易读的行程单文档并作为附件返回，
     * 文件名格式：行程名称_YYYYMMDD.后缀。仅允许导出自己创建的规划。
     *
     * @param planId 规划记录的数据库主键 ID（路径参数）
     * @param format 导出格式：pdf（默认）| md
     * @return 附件形式的文档字节流（PDF 或 Markdown）
     */
    @GetMapping("/export/{planId}")
    public ResponseEntity<byte[]> exportPlan(@PathVariable Long planId,
                                             @RequestParam(defaultValue = "pdf") String format) {
        PlanExportVO vo = planExportService.exportPlan(planId, format);
        boolean isMd = "md".equalsIgnoreCase(format);
        MediaType mediaType = isMd
                ? MediaType.parseMediaType("text/markdown;charset=UTF-8")
                : MediaType.APPLICATION_PDF;
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(vo.getFilename(), StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .body(vo.getContent());
    }

    /**
     * 获取指定规划的完整详情
     *
     * <p>根据规划 ID 返回完整规划数据，仅允许访问自己创建的规划。
     * 用于用户中心点击历史规划后的详情查看，以及通过 URL 参数加载指定规划。
     *
     * @param planId 规划记录的数据库主键 ID（路径参数）
     * @return Result&lt;PlanResultVO&gt; 完整的规划结果
     */
    @GetMapping("/result/{planId}")
    public Result<PlanResultVO> getPlanResult(@PathVariable Long planId) {
        return Result.success(planService.getPlanResult(planId));
    }

    /**
     * 获取最新规划
     *
     * <p>返回当前用户最近创建的一条规划记录。
     * 用于前端从规划表单页跳转到结果页时自动加载最新结果。
     *
     * @return Result&lt;PlanResultVO&gt; 最新的完整规划结果
     */
    @GetMapping("/result/latest")
    public Result<PlanResultVO> getLatestPlanResult() {
        return Result.success(planService.getLatestPlanResult());
    }

    /**
     * 删除指定规划
     *
     * <p>根据规划 ID 删除规划记录，仅允许删除自己创建的规划。
     *
     * @param planId 规划记录的数据库主键 ID（路径参数）
     * @return Result&lt;Void&gt; 删除成功返回空数据
     */
    @DeleteMapping("/result/{planId}")
    public Result<Void> deletePlan(@PathVariable Long planId) {
        planService.deletePlan(planId);
        return Result.success(null);
    }
}
