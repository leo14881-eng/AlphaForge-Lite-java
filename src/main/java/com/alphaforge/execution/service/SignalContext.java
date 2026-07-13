package com.alphaforge.execution.service;

import java.math.BigDecimal;

/**
 * 信号上下文：承载 Python 策略端随信号一并推送的辅助决策数据，
 * 在 {@link OrderExecutionEngine}、{@link TwapExecutionEngine}、{@link PnLAuditor} 之间透传，
 * 避免为每一个新增的信号附加字段都新增一个方法重载。
 *
 * @param averageVolume24h        资产过去24小时平均成交量，驱动TWAP拆单切片数计算；缺失为null时TWAP退化为保守最小切片数
 * @param votingWindowsConfirmed  触发本次信号时，多窗体投票共振机制中投票确认的窗体数；缺失为null
 * @param votingWindowsTotal      触发本次信号时的窗体总数；缺失为null
 */
public record SignalContext(BigDecimal averageVolume24h, Integer votingWindowsConfirmed, Integer votingWindowsTotal) {

    private static final SignalContext EMPTY = new SignalContext(null, null, null);

    /**
     * 无任何辅助数据的空上下文，用于兼容不携带这些字段的旧调用方。
     */
    public static SignalContext empty() {
        return EMPTY;
    }

    /**
     * 格式化投票共振窗体数为 "confirmed/total" 形式，任一字段缺失时返回 "N/A"，供日志强制打印。
     */
    public String votingStreakLabel() {
        if (votingWindowsConfirmed == null || votingWindowsTotal == null) {
            return "N/A";
        }
        return votingWindowsConfirmed + "/" + votingWindowsTotal;
    }
}
