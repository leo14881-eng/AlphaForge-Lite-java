package com.alphaforge.execution.dto;

import com.alphaforge.execution.enums.MarketState;
import com.alphaforge.execution.enums.TradeMode;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 前端看板 - 用户当前持仓展示对象。
 */
@Data
public class PositionDTO {

    /** 资产标的代码 */
    private String asset;

    /** 持仓均价 */
    private BigDecimal avgPrice;

    /** 持仓数量 */
    private BigDecimal quantity;

    /** 持仓市值（quantity * 最新价，由调用方结合实时行情计算后填充，可为空） */
    private BigDecimal marketValue;

    /** 浮动盈亏（USDT，可为空，需结合实时行情计算） */
    private BigDecimal unrealizedPnl;

    /** 状态机当前状态 */
    private MarketState state;

    /** 交易模式 */
    private TradeMode tradeMode;

    /** 持仓最后更新时间 */
    private LocalDateTime updatedTime;
}
