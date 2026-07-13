package com.alphaforge.execution.mapper;

import com.alphaforge.execution.entity.Position;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 持仓状态表 Mapper。
 */
@Mapper
public interface PositionMapper extends BaseMapper<Position> {
}
