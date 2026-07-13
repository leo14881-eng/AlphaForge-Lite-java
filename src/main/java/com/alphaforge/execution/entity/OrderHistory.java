package com.alphaforge.execution.entity;

import com.alphaforge.execution.enums.TradeMode;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 历史订单收益实体，对应表 order_history。
 * 每一条记录代表一次完整的"买入->卖出"闭环交易，由 {@link com.alphaforge.execution.service.PnLAuditor}
 * 在清仓动作完成的瞬间生成并持久化，是收益审计与前端看板的唯一数据来源。
 */
@Data
@TableName("order_history")
public class OrderHistory {

    /** 主键ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属用户ID */
    private Long userId;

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

    /** 本次交易数量 */
    private BigDecimal quantity;

    /** 交易类型：SIMULATION-模拟 / REAL_PLAY-实盘 */
    private TradeMode tradeMode;

    /** 摩擦交易手续费（USDT），按千分之一计提 */
    private BigDecimal feeAmount;

    /** 单笔订单净收益（USDT，已扣除手续费） */
    private BigDecimal netProfit;

    /** 收益率（%） */
    private BigDecimal profitRate;

    /** 触发本次卖出信号时，多窗体投票共振机制中投票确认的窗体数；Python策略端未提供时为null */
    private Integer votingWindowsConfirmed;

    /** 触发本次卖出信号时的窗体总数，与votingWindowsConfirmed搭配构成 voting_streak=confirmed/total 审计口径 */
    private Integer votingWindowsTotal;

    /** 流水记录写入时间 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdTime;
}
