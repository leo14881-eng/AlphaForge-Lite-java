package com.alphaforge.execution.enums;

/**
 * 交易模式枚举：决定订单执行引擎与资产对账服务在运行时选择哪一条执行链路。
 */
public enum TradeMode {

    /**
     * 模拟盘：不触碰真实资金，基于本地虚拟账户与实时行情价进行"虚拟撮合"，
     * 用于策略验证、新用户体验及回归测试。
     */
    SIMULATION,

    /**
     * 实盘：调用币安真实现货账户下单，产生真实资金变动，需严格校验用户 API 密钥与风控限制。
     */
    REAL_PLAY
}
