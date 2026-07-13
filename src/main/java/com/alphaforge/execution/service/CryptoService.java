package com.alphaforge.execution.service;

/**
 * 非对称加解密服务接口：负责用户币安 SecretKey 在落库前后的加解密。
 * 加密使用 RSA 公钥（可下发给任意可信调用方），解密使用 RSA 私钥（仅服务端持有，永不出进程边界）。
 */
public interface CryptoService {

    /**
     * 使用 RSA 公钥加密明文，返回 Base64 编码的密文，可直接落库。
     *
     * @param plainText 明文（如币安 SecretKey）
     * @return Base64 编码的密文
     */
    String encrypt(String plainText);

    /**
     * 使用 RSA 私钥解密 Base64 编码的密文，返回明文。
     *
     * @param cipherTextBase64 Base64 编码的密文
     * @return 解密后的明文
     */
    String decrypt(String cipherTextBase64);
}
