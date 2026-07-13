package com.alphaforge.execution.dto;

import com.alphaforge.execution.enums.TradeMode;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 前端看板 - 历史订单单笔收益明细展示对象。
 */
@Data
public class OrderHistoryDTO {

    /** 订单流水ID */
    private Long id;

    /** 资产标的代码 */
    private String asset;

    /** 买入成交时间 */
    private LocalDateTime buyTime;

    /** 卖出成交时间 */
    private LocalDateTime sellTime;

    /** 买入成交均价 */
    private BigDecimal buyPrice;

    /** 卖出成交均价 */
    private BigDecimal sellPrice;

    /** 交易数量 */
    private BigDecimal quantity;

    /** 交易类型：SIMULATION-模拟 / REAL_PLAY-实盘 */
    private TradeMode tradeMode;

    /** 手续费（USDT） */
    private BigDecimal feeAmount;

    /** 单笔订单净收益（USDT） */
    private BigDecimal netProfit;

    /** 收益率（%） */
    private BigDecimal profitRate;
}
