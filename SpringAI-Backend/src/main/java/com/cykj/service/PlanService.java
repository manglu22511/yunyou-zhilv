package com.cykj.service;

import com.cykj.dto.GeneratePlanRequest;
import com.cykj.dto.PlanHistoryVO;
import com.cykj.dto.PlanResultVO;
import com.cykj.exception.BusinessException;
import com.cykj.service.impl.PlanServiceImpl;

import java.util.List;

/**
 * 旅行规划服务接口
 *
 * <p>定义旅行规划模块的核心业务能力，包括：
 * <ul>
 *   <li>AI 旅行规划生成（调用大模型 + 结果持久化）</li>
 *   <li>历史规划记录查询（列表、详情、最新）</li>
 * </ul>
 *
 * @see PlanServiceImpl
 */
public interface PlanService {

    /**
     * 生成旅行规划
     *
     * <p>根据用户输入的旅行偏好参数，调用 AI 大模型生成结构化旅行规划，
     * 并将完整结果持久化至 MySQL。
     *
     * @param request 旅行规划请求参数（城市、日期、人数、偏好等）
     * @return 完整的规划结果，包含行程概览、预算、每日花费、地图点位、每日行程
     * @throws BusinessException 401 若用户未登录
     * @throws BusinessException 500 若 AI 服务不可用或返回格式异常
     */
    PlanResultVO generatePlan(GeneratePlanRequest request);

    /**
     * 获取当前用户的历史规划列表
     *
     * <p>查询当前登录用户的所有规划记录，按创建时间倒序排列。
     * 返回精简视图（不含完整规划内容），用于用户中心列表展示。
     *
     * @return 历史规划列表（按创建时间倒序）
     * @throws BusinessException 401 若用户未登录
     */
    List<PlanHistoryVO> getHistory();

    /**
     * 获取指定规划的完整详情
     *
     * <p>根据规划 ID 查询完整规划数据，仅允许访问自己创建的规划。
     *
     * @param planId 规划记录的数据库主键 ID
     * @return 完整的规划结果
     * @throws BusinessException 401 若用户未登录
     * @throws BusinessException 404 若规划记录不存在
     * @throws BusinessException 403 若规划不属于当前用户
     */
    PlanResultVO getPlanResult(Long planId);

    /**
     * 获取当前用户最新一条规划
     *
     * <p>查询当前登录用户最近创建的一条规划记录，用于自动加载最新结果。
     *
     * @return 最新的完整规划结果
     * @throws BusinessException 401 若用户未登录
     * @throws BusinessException 404 若用户没有任何规划记录
     */
    PlanResultVO getLatestPlanResult();

    /**
     * 删除指定规划
     *
     * <p>根据规划 ID 删除规划记录，仅允许删除自己创建的规划。
     *
     * @param planId 规划记录的数据库主键 ID
     * @throws BusinessException 401 若用户未登录
     * @throws BusinessException 404 若规划记录不存在
     * @throws BusinessException 403 若规划不属于当前用户
     */
    void deletePlan(Long planId);
}
