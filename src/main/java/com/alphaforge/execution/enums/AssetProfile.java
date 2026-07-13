package com.alphaforge.execution.enums;

/**
 * 资产画像标签枚举。
 * 回测证明一组策略参数无法通吃全场：主流资产需要敏感度优先，高波动妖币需要抗洗盘的迟滞性优先，
 * 二者的推荐参数互相冲突，必须按标签分别路由，详见 {@link com.alphaforge.execution.service.StrategyProfileService}。
 */
public enum AssetProfile {

    /**
     * 主流资产（如 BTC、ETH）：核心诉求是 Lead Time（敏感发现），采用高 Weight_A / 低 Weight_B / 短迟滞窗口。
     */
    CORE,

    /**
     * 高波动妖币（如 PEPE、DOGE）：核心诉求是 Crash Coverage（安全逃顶），采用低 Weight_A / 高 Weight_B / 长迟滞窗口。
     */
    MEME
}
