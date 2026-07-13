package com.alphaforge.execution.service;

import com.alphaforge.execution.entity.UserStrategy;
import com.alphaforge.execution.enums.AssetProfile;

import java.math.BigDecimal;

/**
 * 资产画像标签路由服务：主流资产（CORE）需要高敏感度、高波动妖币（MEME）需要抗洗盘迟滞性，
 * 二者推荐参数互相冲突，本服务负责按标签初始化推荐参数、校验参数边界，杜绝跨画像混用。
 */
public interface StrategyProfileService {

    /**
     * 解析或初始化某个"用户+资产"的策略路由记录：已存在则直接返回，不存在则按 inferredProfile
     * 的推荐预设自动建档。供交易执行引擎在建仓前被动调用，不做强校验（不阻断交易流程）。
     *
     * @param userId          用户ID
     * @param asset           资产标的代码
     * @param inferredProfile 推断出的画像标签（未建档时用于初始化）
     * @return 当前生效的策略路由记录
     */
    UserStrategy resolveOrInitProfile(Long userId, String asset, AssetProfile inferredProfile);

    /**
     * 显式保存/更新某个"用户+资产"的策略路由参数（供策略配置API调用），
     * 保存前强制执行边界校验，参数与画像标签不匹配时拒绝写入（拒绝混用）。
     *
     * @param userId           用户ID
     * @param asset            资产标的代码
     * @param profile          资产画像标签
     * @param weightA          敏感度权重，为null时使用画像推荐预设
     * @param weightB          抗洗盘权重，为null时使用画像推荐预设
     * @param hysteresisWindow 迟滞确认窗口，为null时使用画像推荐预设
     * @return 保存后的策略路由记录
     */
    UserStrategy saveProfile(Long userId, String asset, AssetProfile profile,
                              BigDecimal weightA, BigDecimal weightB, Integer hysteresisWindow);

    /**
     * 按资产代码推断默认画像标签：内置主流资产白名单（BTC、ETH等）判定为 CORE，其余一律判定为 MEME。
     *
     * @param asset 资产标的代码
     * @return 推断出的画像标签
     */
    AssetProfile inferDefaultProfile(String asset);
}
