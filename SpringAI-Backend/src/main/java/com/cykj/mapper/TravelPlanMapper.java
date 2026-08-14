package com.cykj.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cykj.entity.TravelPlan;
import com.cykj.service.impl.PlanServiceImpl;

/**
 * 旅行规划 Mapper 接口
 *
 * <p>继承 MyBatis-Plus 的 BaseMapper，自动获得基础 CRUD 能力：
 * <ul>
 *   <li>insert — 新增规划记录</li>
 *   <li>selectById — 根据 ID 查询规划</li>
 *   <li>selectList — 条件查询列表（通过 QueryWrapper）</li>
 *   <li>selectOne — 条件查询单条（用于获取最新规划）</li>
 *   <li>updateById — 更新规划记录</li>
 * </ul>
 *
 * <p>无需自定义 SQL，所有查询通过 MyBatis-Plus 的 QueryWrapper 构建条件。
 *
 * @see TravelPlan
 * @see PlanServiceImpl
 */
public interface TravelPlanMapper extends BaseMapper<TravelPlan> {
}
