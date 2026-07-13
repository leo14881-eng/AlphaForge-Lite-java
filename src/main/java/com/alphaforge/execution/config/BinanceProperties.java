package com.alphaforge.execution.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 币安接口相关配置属性，对应 application.yml 中 alphaforge.binance 前缀配置项。
 * 仅供 {@link com.alphaforge.execution.enums.TradeMode#REAL_PLAY} 实盘链路使用。
 */
@Data
@Component
@ConfigurationProperties(prefix = "alphaforge.binance")
public class BinanceProperties {

    /** 币安 REST API 基础地址 */
    private String restBaseUrl = "https://api.binance.com";

    /** 请求有效时间窗口（毫秒），用于签名请求的 recvWindow 参数 */
    private long recvWindow = 5000L;
}
