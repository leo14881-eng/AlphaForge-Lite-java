package com.alphaforge.execution.service;

import com.alphaforge.execution.entity.OrderHistory;
import com.alphaforge.execution.enums.TradeMode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 收益审计计算器：在清仓动作执行完毕的瞬间被调用，负责计提摩擦手续费、
 * 精确计算单笔订单的绝对净收益与收益率，并将完整流水持久化写入 order_history 表。
 * 全平台唯一的"钱怎么算"逻辑收口点，{@link OrderExecutionEngine} 不得自行重复计算收益。
 */
public interface PnLAuditor {

    /**
     * 审计并记录一笔完整的买入->卖出闭环交易。
     *
     * @param userId                  用户ID
     * @param asset                   资产标的代码
     * @param buyTime                 买入成交时间
     * @param sellTime                卖出成交时间
     * @param buyPrice                买入成交均价
     * @param sellPrice               卖出成交均价
     * @param quantity                交易数量
     * @param tradeMode               交易模式：模拟 / 实盘
     * @param votingWindowsConfirmed  触发本次卖出信号时，多窗体投票共振机制中投票确认的窗体数，可为null
     * @param votingWindowsTotal      触发本次卖出信号时的窗体总数，可为null
     * @return 已持久化的订单流水实体（含计算出的手续费、净收益、收益率），
     *         调用方可据此获取 {@code sellAmount - feeAmount} 作为实际到账金额
     */
    OrderHistory auditAndRecord(Long userId, String asset, LocalDateTime buyTime, LocalDateTime sellTime,
                                 BigDecimal buyPrice, BigDecimal sellPrice, BigDecimal quantity, TradeMode tradeMode,
                                 Integer votingWindowsConfirmed, Integer votingWindowsTotal);
}
