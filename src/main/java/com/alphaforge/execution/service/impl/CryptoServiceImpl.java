package com.alphaforge.execution.service.impl;

import com.alphaforge.execution.config.CryptoProperties;
import com.alphaforge.execution.exception.BusinessException;
import com.alphaforge.execution.service.CryptoService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * RSA 非对称加解密服务实现。
 * 密钥对来自 {@link CryptoProperties}（应用启动时由环境变量 / KMS 注入），
 * 采用 RSA/ECB/OAEPWithSHA-256AndMGF1Padding 填充方案，安全强度满足 SecretKey 这类短明文的加密需求。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CryptoServiceImpl implements CryptoService {

    private static final String ALGORITHM = "RSA";
    private static final String TRANSFORMATION = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding";

    private final CryptoProperties cryptoProperties;

    /** 解析后的公钥对象，启动时预加载，避免每次加解密重复解析 Base64 与 KeyFactory 开销 */
    private volatile PublicKey publicKey;

    /** 解析后的私钥对象 */
    private volatile PrivateKey privateKey;

    /**
     * 应用启动阶段尝试预加载密钥对；若配置未下发（例如本地开发环境尚未申请证书），
     * 仅记录警告日志而不阻断启动，实际调用 encrypt/decrypt 时再抛出明确的业务异常。
     */
    @PostConstruct
    public void init() {
        try {
            if (cryptoProperties.getRsaPublicKey() != null && !cryptoProperties.getRsaPublicKey().isBlank()) {
                this.publicKey = loadPublicKey(cryptoProperties.getRsaPublicKey());
            }
            if (cryptoProperties.getRsaPrivateKey() != null && !cryptoProperties.getRsaPrivateKey().isBlank()) {
                this.privateKey = loadPrivateKey(cryptoProperties.getRsaPrivateKey());
            }
        } catch (Exception e) {
            log.warn("RSA 密钥对预加载失败，加解密功能暂不可用，请检查 alphaforge.crypto 配置：{}", e.getMessage());
        }
    }

    @Override
    public String encrypt(String plainText) {
        if (publicKey == null) {
            throw new BusinessException("RSA 公钥未配置，无法执行加密操作，请检查 alphaforge.crypto.rsa-public-key 配置");
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, publicKey);
            byte[] cipherBytes = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(cipherBytes);
        } catch (Exception e) {
            log.error("RSA 加密失败", e);
            throw new BusinessException("密钥加密失败：" + e.getMessage());
        }
    }

    @Override
    public String decrypt(String cipherTextBase64) {
        if (privateKey == null) {
            throw new BusinessException("RSA 私钥未配置，无法执行解密操作，请检查 alphaforge.crypto.rsa-private-key 配置");
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, privateKey);
            byte[] plainBytes = cipher.doFinal(Base64.getDecoder().decode(cipherTextBase64));
            return new String(plainBytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("RSA 解密失败", e);
            throw new BusinessException("密钥解密失败：" + e.getMessage());
        }
    }

    private PublicKey loadPublicKey(String base64Key) throws Exception {
        byte[] keyBytes = Base64.getDecoder().decode(base64Key);
        X509EncodedKeySpec spec = new X509EncodedKeySpec(keyBytes);
        return KeyFactory.getInstance(ALGORITHM).generatePublic(spec);
    }

    private PrivateKey loadPrivateKey(String base64Key) throws Exception {
        byte[] keyBytes = Base64.getDecoder().decode(base64Key);
        PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(keyBytes);
        return KeyFactory.getInstance(ALGORITHM).generatePrivate(spec);
    }
}
