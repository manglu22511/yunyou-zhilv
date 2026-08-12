package com.cykj.service;

import com.cykj.dto.PlanExportVO;

/**
 * 行程单导出服务
 *
 * <p>将历史旅行规划的完整内容整理为规范、易读的文档（PDF / Markdown），
 * 用于用户中心历史行程的"导出"功能。
 */
public interface PlanExportService {

    /**
     * 导出指定规划的行程单
     *
     * <p>按指定格式（pdf / md）提取规划的全部内容（行程名称、日期、目的地、
     * 每日行程、景点、交通、住宿、餐饮、备注等）生成文档字节流，
     * 并返回符合"行程名称_YYYYMMDD.后缀"约定的下载文件名。
     *
     * @param planId 规划记录的数据库主键 ID
     * @param format 导出格式：pdf（默认）| md
     * @return 文档内容与下载文件名
     * @throws com.cykj.exception.BusinessException 401 未登录；404 规划不存在；403 无权访问；500 生成失败
     */
    PlanExportVO exportPlan(Long planId, String format);
}
