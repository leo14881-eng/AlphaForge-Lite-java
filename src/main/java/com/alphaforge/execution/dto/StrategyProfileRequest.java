package com.alphaforge.execution.dto;

import com.alphaforge.execution.enums.AssetProfile;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 资产画像路由配置请求体：供租户显式设置某个资产的 CORE/MEME 画像与参数（可选，缺省走推荐预设）。
 */
@Data
public class StrategyProfileRequest {

    /** 用户ID，必填 */
    @NotNull(message = "用户ID不能为空")
    private Long userId;

    /** 资产标的代码，必填 */
    @NotBlank(message = "资产标的不能为空")
    private String asset;

    /** 资产画像标签：CORE / MEME，必填 */
    @NotNull(message = "资产画像标签不能为空")
    private AssetProfile assetProfile;

    /** 敏感度权重，缺省使用画像推荐预设 */
    private BigDecimal weightA;

    /** 抗洗盘权重，缺省使用画像推荐预设 */
    private BigDecimal weightB;

    /** 迟滞确认窗口，缺省使用画像推荐预设 */
    private Integer hysteresisWindow;
}
