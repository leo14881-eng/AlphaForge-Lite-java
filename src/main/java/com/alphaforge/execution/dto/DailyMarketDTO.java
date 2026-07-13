package com.alphaforge.execution.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 前端每日行情代理展示对象（预留）。
 * 由 {@link com.alphaforge.execution.controller.MarketDataController} 对接币安现货日K线接口后转换填充，
 * 当前版本先固化数据结构，实际数据拉取逻辑在实盘模块联调阶段接入。
 */
@Data
public class DailyMarketDTO {

    /** 资产标的代码 */
    private String asset;

    /** 交易日期 */
    private LocalDate tradeDate;

    /** 开盘价 */
    private BigDecimal openPrice;

    /** 最高价 */
    private BigDecimal highPrice;

    /** 最低价 */
    private BigDecimal lowPrice;

    /** 收盘价 */
    private BigDecimal closePrice;

    /** 成交量 */
    private BigDecimal volume;

    /** 涨跌幅（%） */
    private BigDecimal changeRate;
}
