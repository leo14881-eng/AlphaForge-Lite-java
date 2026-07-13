package com.alphaforge.execution.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * TWAP（时间加权平均）拆单配置。
 * 策略研发层（Python）仅基于日线级 OHLCV 数据做出判定，无法评估微观盘口的买卖单深度与突发踩踏风险；
 * 实盘卖出必须通过 TWAP 拆单对冲这一物理限制，相关参数见 {@link com.alphaforge.execution.service.TwapExecutionEngine}。
 */
@Data
@Component
@ConfigurationProperties(prefix = "alphaforge.twap")
public class TwapProperties {

    /** 最小切片数，即便持仓很小也至少拆成这么多笔，避免单笔金额过大冲击盘口 */
    private int minSlices = 3;

    /** 最大切片数，避免持仓过大时切片数量失控导致执行窗口拉得过长 */
    private int maxSlices = 10;

    /** 拆单执行窗口下限（分钟） */
    private int windowMinMinutes = 5;

    /** 拆单执行窗口上限（分钟） */
    private int windowMaxMinutes = 15;

    /** 单笔切片数量占资产24小时平均成交量的最大参与率，超过此比例则需要更多切片摊薄冲击 */
    private BigDecimal maxParticipationRatio = new BigDecimal("0.02");
}
