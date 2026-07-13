package com.alphaforge.execution.service;

import com.alphaforge.execution.entity.UserApiKey;

import java.math.BigDecimal;

/**
 * 币安现货下单网关接口：统一封装真实市价单的签名、请求发送与响应解析，
 * 是 {@link OrderExecutionEngine}（建仓）与 {@link TwapExecutionEngine}（TWAP拆单卖出）
 * 共用的唯一网络下单出口，避免下单逻辑在多处重复实现。
 */
public interface BinanceOrderGateway {

    /**
     * 提交一笔市价单（预留：实盘联调阶段接入真实币安网络环境后即可直接生效）。
     *
     * @param apiKey          用户API密钥
     * @param symbol          交易对，如 SOLUSDT
     * @param side            BUY / SELL
     * @param amount          买入时为花费的 USDT 金额（quoteOrderQty），卖出时为标的数量（quantity）
     * @param isQuoteOrderQty true 表示 amount 为 quoteOrderQty，false 表示 amount 为 quantity
     * @return 订单成交结果（成交数量、成交均价）
     */
    OrderFillResult placeMarketOrder(UserApiKey apiKey, String symbol, String side,
                                      BigDecimal amount, boolean isQuoteOrderQty);

    /**
     * 订单成交结果。
     *
     * @param orderId            币安订单ID
     * @param executedQty        实际成交数量
     * @param cummulativeQuoteQty 实际成交金额（USDT）
     */
    record OrderFillResult(Long orderId, BigDecimal executedQty, BigDecimal cummulativeQuoteQty) {

        /**
         * 计算本次成交均价；成交数量为0时返回传入的兜底价，避免除零异常。
         */
        public BigDecimal avgPrice(BigDecimal fallbackPrice) {
            if (executedQty == null || executedQty.compareTo(BigDecimal.ZERO) <= 0) {
                return fallbackPrice;
            }
            return cummulativeQuoteQty.divide(executedQty, 8, java.math.RoundingMode.HALF_UP);
        }
    }
}
