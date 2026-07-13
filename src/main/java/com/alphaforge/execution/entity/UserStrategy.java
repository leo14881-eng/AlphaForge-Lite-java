package com.alphaforge.execution.entity;

import com.alphaforge.execution.enums.AssetProfile;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 租户策略参数路由实体，对应表 user_strategies。
 * 记录每个租户在每个资产标的上生效的画像标签与对应参数，是资产标签化动态参数路由的唯一真源，
 * 由 {@link com.alphaforge.execution.service.StrategyProfileService} 统一管理，杜绝跨画像混用参数。
 */
@Data
@TableName("user_strategies")
public class UserStrategy {

    /** 主键ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属用户ID */
    private Long userId;

    /** 资产标的代码 */
    private String asset;

    /** 资产画像标签：CORE-主流资产 / MEME-高波动妖币 */
    private AssetProfile assetProfile;

    /** 敏感度权重（Lead Time 导向），CORE资产应取高值 */
    private BigDecimal weightA;

    /** 抗洗盘权重（Crash Coverage 导向），MEME资产应取高值 */
    private BigDecimal weightB;

    /** 迟滞确认窗口（tick数），画像不同推荐窗口不同，窗口越大越抗洗盘噪声但发现越迟钝 */
    private Integer hysteresisWindow;

    /** 创建时间 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdTime;

    /** 更新时间 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedTime;
}
