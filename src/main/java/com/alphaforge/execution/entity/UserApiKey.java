package com.alphaforge.execution.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户币安 API 密钥实体，对应表 user_api_keys。
 * SecretKey 在写入数据库前必须经过 {@link com.alphaforge.execution.service.CryptoService} 的 RSA 公钥加密，
 * 读取解密时使用服务端私钥，私钥永远不落库、不出进程边界。
 */
@Data
@TableName("user_api_keys")
public class UserApiKey {

    /** 主键ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属用户ID，关联 users.id */
    private Long userId;

    /** 币安 API Key（公开标识，明文存储） */
    private String binanceApiKey;

    /** 币安 Secret Key 经 RSA 非对称加密后的 Base64 密文 */
    private String binanceSecretKeyEnc;

    /** 是否为当前生效密钥：true-激活 false-停用 */
    private Boolean isActive;

    /** 创建时间 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdTime;

    /** 更新时间 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedTime;
}
