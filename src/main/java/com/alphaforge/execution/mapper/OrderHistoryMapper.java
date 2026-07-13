package com.alphaforge.execution.mapper;

import com.alphaforge.execution.entity.OrderHistory;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 历史订单收益表 Mapper。
 */
@Mapper
public interface OrderHistoryMapper extends BaseMapper<OrderHistory> {
}
