package com.alphaforge.execution.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * 交易相关配置属性，对应 application.yml 中 alphaforge.trade 前缀配置项。
 */
@Data
@Component
@ConfigurationProperties(prefix = "alphaforge.trade")
public class TradeProperties {

    /** 摩擦交易手续费率，默认千分之一（0.001） */
    private BigDecimal feeRate = new BigDecimal("0.001");

    /**
     * 单次建仓使用可用资金的比例（0~1），默认 1.0 表示全仓单标的进场，
     * 与状态机"单标的 DISCOVERY -> RUNNING -> EXIT"的一次性进出场哲学保持一致。
     */
    private BigDecimal buyRatio = BigDecimal.ONE;
}
