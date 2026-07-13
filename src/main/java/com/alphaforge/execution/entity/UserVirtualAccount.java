package com.alphaforge.execution.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 用户虚拟账户实体，对应表 user_virtual_account。
 * 仅在 {@link com.alphaforge.execution.enums.TradeMode#SIMULATION} 模式下使用，
 * 作为本地"虚拟撮合"的资金池，不与任何真实资产发生关联。
 */
@Data
@TableName("user_virtual_account")
public class UserVirtualAccount {

    /** 主键ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属用户ID */
    private Long userId;

    /** 虚拟账户可用 USDT 余额 */
    private BigDecimal usdtBalance;

    /** 冻结中的 USDT 余额（挂单占用，预留字段） */
    private BigDecimal frozenBalance;

    /** 最后更新时间 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedTime;
}
