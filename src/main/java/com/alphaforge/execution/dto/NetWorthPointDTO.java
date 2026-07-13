package com.alphaforge.execution.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 前端看板 - 实时资产净值曲线数据点。
 * 由 {@link com.alphaforge.execution.service.BinanceAccountService#getTotalAssetUsdt} 在每次调用时
 * 打点生成，前端按时间序列渲染净值走势折线图。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class NetWorthPointDTO {

    /** 打点时刻 */
    private LocalDateTime time;

    /** 当前总资产净值（USDT） */
    private BigDecimal totalAssetUsdt;
}
