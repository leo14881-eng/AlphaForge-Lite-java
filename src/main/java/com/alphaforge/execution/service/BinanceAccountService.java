package com.alphaforge.execution.service;

import com.alphaforge.execution.enums.TradeMode;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 币安账户对账服务接口：根据交易模式动态切换资产获取链路。
 * SIMULATION 模式读取本地虚拟账户表；REAL_PLAY 模式对接币安真实钱包接口。
 */
public interface BinanceAccountService {

    /**
     * 获取用户当前总资产净值（USDT计价），使用持仓均价估算持仓市值。
     *
     * @param userId 用户ID
     * @param mode   交易模式，决定走虚拟账户还是真实钱包
     * @return 总资产净值（USDT）
     */
    BigDecimal getTotalAssetUsdt(Long userId, TradeMode mode);

    /**
     * 获取用户当前总资产净值（USDT计价），使用调用方传入的实时行情价精确计算持仓市值，
     * 用于前端净值曲线打点等对精度要求较高的场景。
     *
     * @param userId         用户ID
     * @param mode           交易模式
     * @param latestPriceMap 资产代码 -> 最新价格 的映射，缺失的资产退化为持仓均价估算
     * @return 总资产净值（USDT）
     */
    BigDecimal getTotalAssetUsdt(Long userId, TradeMode mode, Map<String, BigDecimal> latestPriceMap);

    /**
     * 获取用户虚拟账户可用 USDT 余额（仅 SIMULATION 模式使用）。
     *
     * @param userId 用户ID
     * @return 虚拟账户可用余额
     */
    BigDecimal getVirtualUsdtBalance(Long userId);

    /**
     * 扣减用户虚拟账户 USDT 余额（买入时调用），要求调用方已持有该用户的并发锁。
     *
     * @param userId 用户ID
     * @param amount 扣减金额（必须为正数）
     */
    void deductVirtualBalance(Long userId, BigDecimal amount);

    /**
     * 增加用户虚拟账户 USDT 余额（卖出回款时调用），要求调用方已持有该用户的并发锁。
     *
     * @param userId 用户ID
     * @param amount 增加金额（必须为正数）
     */
    void increaseVirtualBalance(Long userId, BigDecimal amount);

    /**
     * 查询币安真实现货钱包 USDT 余额（仅 REAL_PLAY 模式使用，预留网络请求实现）。
     *
     * @param userId 用户ID
     * @return 真实钱包 USDT 余额（free + locked）
     */
    BigDecimal getRealWalletUsdtBalance(Long userId);

    /**
     * 查询币安真实现货钱包 USDT 可用余额（仅 free，不含挂单占用的 locked），用于计算建仓金额。
     *
     * @param userId 用户ID
     * @return 真实钱包 USDT 可用余额
     */
    BigDecimal getRealWalletUsdtFreeBalance(Long userId);
}
