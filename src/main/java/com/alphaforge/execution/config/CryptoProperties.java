package com.alphaforge.execution.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 加密相关配置属性，对应 application.yml 中 alphaforge.crypto 前缀配置项。
 * RSA 密钥对建议通过环境变量或 KMS 下发，禁止硬编码进代码仓库。
 */
@Data
@Component
@ConfigurationProperties(prefix = "alphaforge.crypto")
public class CryptoProperties {

    /** RSA 公钥（Base64编码，X.509格式），用于加密用户的币安 SecretKey */
    private String rsaPublicKey;

    /** RSA 私钥（Base64编码，PKCS8格式），仅服务端持有，用于解密 */
    private String rsaPrivateKey;
}
