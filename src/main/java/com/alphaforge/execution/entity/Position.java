package com.alphaforge.execution.entity;

import com.alphaforge.execution.enums.MarketState;
import com.alphaforge.execution.enums.TradeMode;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 实时持仓状态实体，对应表 positions。
 * 这是状态机的核心落库对象：每个 (userId, asset, tradeMode) 三元组唯一对应一行持仓记录，
 * {@link com.alphaforge.execution.service.OrderExecutionEngine} 对该记录的读写必须持有并发锁。
 */
@Data
@TableName("positions")
public class Position {

    /** 主键ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属用户ID */
    private Long userId;

    /** 资产标的代码，如 SOL、DOGE 等 */
    private String asset;

    /** 持仓均价（USDT计价） */
    private BigDecimal avgPrice;

    /** 持仓数量 */
    private BigDecimal quantity;

    /** 状态机当前状态：SLEEP/DISCOVERY/RUNNING/EXIT */
    private MarketState state;

    /** 该持仓所属交易模式：SIMULATION-模拟盘 / REAL_PLAY-实盘 */
    private TradeMode tradeMode;

    /** 首次建仓时间 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdTime;

    /** 状态最后更新时间 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedTime;
}
