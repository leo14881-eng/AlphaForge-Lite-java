package com.alphaforge.execution.service.impl;

import com.alphaforge.execution.config.TradeProperties;
import com.alphaforge.execution.entity.OrderHistory;
import com.alphaforge.execution.enums.TradeMode;
import com.alphaforge.execution.mapper.OrderHistoryMapper;
import com.alphaforge.execution.service.PnLAuditor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

/**
 * 收益审计计算器实现。
 * 计费口径：以卖出成交金额（sellPrice * quantity）为基数，按 {@link TradeProperties#getFeeRate()}
 * 计提千分之一摩擦手续费；净收益 = 卖出金额 - 买入金额 - 手续费；收益率 = 净收益 / 买入金额 * 100%。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PnLAuditorImpl implements PnLAuditor {

    /** 金额类字段统一保留 8 位小数，与 positions/order_history 表的 DECIMAL(20,8) 精度对齐 */
    private static final int AMOUNT_SCALE = 8;

    /** 收益率保留 4 位小数，与 order_history.profit_rate 的 DECIMAL(10,4) 精度对齐 */
    private static final int RATE_SCALE = 4;

    private final OrderHistoryMapper orderHistoryMapper;
    private final TradeProperties tradeProperties;

    @Override
    public OrderHistory auditAndRecord(Long userId, String asset, LocalDateTime buyTime, LocalDateTime sellTime,
                                        BigDecimal buyPrice, BigDecimal sellPrice, BigDecimal quantity,
                                        TradeMode tradeMode, Integer votingWindowsConfirmed, Integer votingWindowsTotal) {
        BigDecimal buyAmount = buyPrice.multiply(quantity);
        BigDecimal sellAmount = sellPrice.multiply(quantity);

        // 摩擦交易手续费：按卖出成交金额的千分之一计提
        BigDecimal feeAmount = sellAmount.multiply(tradeProperties.getFeeRate())
                .setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);

        // 绝对净收益（USDT）= 卖出金额 - 买入金额 - 手续费
        BigDecimal netProfit = sellAmount.subtract(buyAmount).subtract(feeAmount)
                .setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);

        // 收益率（%）= 净收益 / 买入金额 * 100，买入金额为0时（理论上不应发生）兜底为0，避免除零异常
        BigDecimal profitRate = buyAmount.compareTo(BigDecimal.ZERO) == 0
                ? BigDecimal.ZERO
                : netProfit.divide(buyAmount, RATE_SCALE + 4, RoundingMode.HALF_UP)
                        .multiply(new BigDecimal("100"))
                        .setScale(RATE_SCALE, RoundingMode.HALF_UP);

        OrderHistory record = new OrderHistory();
        record.setUserId(userId);
        record.setAsset(asset);
        record.setBuyTime(buyTime);
        record.setSellTime(sellTime);
        record.setBuyPrice(buyPrice.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP));
        record.setSellPrice(sellPrice.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP));
        record.setQuantity(quantity.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP));
        record.setTradeMode(tradeMode);
        record.setFeeAmount(feeAmount);
        record.setNetProfit(netProfit);
        record.setProfitRate(profitRate);
        record.setVotingWindowsConfirmed(votingWindowsConfirmed);
        record.setVotingWindowsTotal(votingWindowsTotal);

        orderHistoryMapper.insert(record);

        // 强制记录本次信号所基于的共振投票窗体数，供异常回撤发生时作为风控熔断的审计依据
        String votingStreak = (votingWindowsConfirmed == null || votingWindowsTotal == null)
                ? "N/A"
                : votingWindowsConfirmed + "/" + votingWindowsTotal;
        log.info("收益审计完成：userId={}, asset={}, netProfit={} USDT, profitRate={}%, voting_streak={}",
                userId, asset, netProfit, profitRate, votingStreak);
        return record;
    }
}
