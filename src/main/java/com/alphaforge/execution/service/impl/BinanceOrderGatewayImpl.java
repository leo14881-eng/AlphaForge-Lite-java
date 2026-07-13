package com.alphaforge.execution.service.impl;

import com.alphaforge.execution.config.BinanceProperties;
import com.alphaforge.execution.entity.UserApiKey;
import com.alphaforge.execution.service.BinanceOrderGateway;
import com.alphaforge.execution.service.CryptoService;
import com.alphaforge.execution.util.BinanceSignatureUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;

/**
 * 币安现货下单网关实现。
 * 预留：POST /api/v3/order 市价单接口，实盘联调阶段接入真实网络环境后即可直接生效。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BinanceOrderGatewayImpl implements BinanceOrderGateway {

    private final CryptoService cryptoService;
    private final BinanceProperties binanceProperties;

    private final RestClient restClient = RestClient.create();

    @Override
    public OrderFillResult placeMarketOrder(UserApiKey apiKey, String symbol, String side,
                                             BigDecimal amount, boolean isQuoteOrderQty) {
        String secretKey = cryptoService.decrypt(apiKey.getBinanceSecretKeyEnc());
        long timestamp = System.currentTimeMillis();

        String amountParam = isQuoteOrderQty ? "quoteOrderQty=" + amount : "quantity=" + amount;
        String queryString = "symbol=" + symbol + "&side=" + side + "&type=MARKET&" + amountParam
                + "&timestamp=" + timestamp + "&recvWindow=" + binanceProperties.getRecvWindow();
        String signature = BinanceSignatureUtil.sign(queryString, secretKey);

        OrderFillResult result = restClient.post()
                .uri(binanceProperties.getRestBaseUrl() + "/api/v3/order?" + queryString + "&signature=" + signature)
                .header("X-MBX-APIKEY", apiKey.getBinanceApiKey())
                .retrieve()
                .body(OrderFillResult.class);

        log.info("币安市价单已提交：symbol={}, side={}, {}={}, orderId={}",
                symbol, side, isQuoteOrderQty ? "quoteOrderQty" : "quantity", amount,
                result == null ? null : result.orderId());
        return result;
    }
}
