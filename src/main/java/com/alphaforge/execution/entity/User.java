package com.alphaforge.execution.entity;

import com.alphaforge.execution.enums.TradeMode;
import com.alphaforge.execution.enums.UserStatus;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 租户用户实体，对应表 users。
 * 每一个用户即为 SaaS 平台上的一个独立租户，拥有独立的持仓、订单流水与虚拟账户。
 */
@Data
@TableName("users")
public class User {

    /** 用户主键ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 登录用户名（租户唯一标识） */
    private String username;

    /** 密码哈希值（BCrypt等不可逆加密，禁止明文存储） */
    private String passwordHash;

    /** 账户状态：ACTIVE-正常 / DISABLED-已禁用 */
    private UserStatus status;

    /** 该用户当前生效的交易模式：SIMULATION-模拟盘 / REAL_PLAY-实盘 */
    private TradeMode tradeMode;

    /** 逻辑删除标记：0-未删除 1-已删除 */
    @TableLogic
    private Integer deleted;

    /** 账户创建时间 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdTime;

    /** 最后更新时间 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedTime;
}
