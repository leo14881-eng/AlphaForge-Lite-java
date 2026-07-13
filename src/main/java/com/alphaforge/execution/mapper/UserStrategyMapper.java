package com.alphaforge.execution.mapper;

import com.alphaforge.execution.entity.UserStrategy;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 租户策略参数路由表 Mapper。
 */
@Mapper
public interface UserStrategyMapper extends BaseMapper<UserStrategy> {
}
