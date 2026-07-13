package com.alphaforge.execution.util;

import com.alphaforge.execution.exception.BusinessException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

/**
 * 币安请求签名工具类：统一封装 HMAC-SHA256 签名算法，供账户查询、下单等所有需要签名的请求复用，
 * 避免签名逻辑在多个 Service 中重复实现造成的不一致风险。
 */
public final class BinanceSignatureUtil {

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private BinanceSignatureUtil() {
    }

    /**
     * 使用币安要求的 HMAC-SHA256 算法对请求参数签名。
     *
     * @param data      待签名的原始查询字符串
     * @param secretKey 用户币安 SecretKey 明文（调用方需已完成 RSA 解密）
     * @return 十六进制格式的签名结果
     */
    public static String sign(String data, String secretKey) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secretKey.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            byte[] hash = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new BusinessException("币安请求签名失败：" + e.getMessage());
        }
    }
}
