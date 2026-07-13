package com.alphaforge.execution.service.impl;

import com.alphaforge.execution.entity.UserStrategy;
import com.alphaforge.execution.enums.AssetProfile;
import com.alphaforge.execution.exception.BusinessException;
import com.alphaforge.execution.mapper.UserStrategyMapper;
import com.alphaforge.execution.service.StrategyProfileService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Set;

/**
 * 资产画像标签路由服务实现。
 * CORE（主流资产，敏感发现优先）与 MEME（高波动妖币，安全逃顶优先）的推荐参数互相冲突，
 * 本实现在写入前强制执行边界校验，拒绝任何跨画像混用的参数组合。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StrategyProfileServiceImpl implements StrategyProfileService {

    /** 内置主流资产白名单：命中则默认判定为 CORE，其余一律判定为 MEME */
    private static final Set<String> CORE_ASSET_WHITELIST = Set.of("BTC", "ETH");

    /** CORE 画像推荐预设：敏感度优先 */
    private static final BigDecimal CORE_WEIGHT_A = new BigDecimal("0.800");
    private static final BigDecimal CORE_WEIGHT_B = new BigDecimal("0.200");
    private static final int CORE_HYSTERESIS_WINDOW = 2;

    /** MEME 画像推荐预设：安全逃顶优先 */
    private static final BigDecimal MEME_WEIGHT_A = new BigDecimal("0.050");
    private static final BigDecimal MEME_WEIGHT_B = new BigDecimal("0.950");
    private static final int MEME_HYSTERESIS_WINDOW = 4;

    /** 权重之和允许的浮点误差容限 */
    private static final BigDecimal WEIGHT_SUM_TOLERANCE = new BigDecimal("0.001");

    /** CORE 画像的迟滞窗口合法区间（覆盖研发层3年/9年回测中2->4的漂移带，超出则视为过拟合风险） */
    private static final int CORE_WINDOW_MIN = 1;
    private static final int CORE_WINDOW_MAX = 3;

    /** MEME 画像的迟滞窗口合法区间 */
    private static final int MEME_WINDOW_MIN = 3;
    private static final int MEME_WINDOW_MAX = 6;

    private final UserStrategyMapper userStrategyMapper;

    @Override
    public UserStrategy resolveOrInitProfile(Long userId, String asset, AssetProfile inferredProfile) {
        UserStrategy existing = findExisting(userId, asset);
        if (existing != null) {
            if (existing.getAssetProfile() != inferredProfile) {
                log.warn("资产画像与已建档记录不一致，本次交易沿用已建档画像，不做静默改写："
                                + "userId={}, asset={}, 已建档={}, 本次推断={}",
                        userId, asset, existing.getAssetProfile(), inferredProfile);
            }
            return existing;
        }
        UserStrategy created = buildPreset(userId, asset, inferredProfile);
        userStrategyMapper.insert(created);
        log.info("资产画像路由自动建档：userId={}, asset={}, profile={}, weightA={}, weightB={}, hysteresisWindow={}",
                userId, asset, created.getAssetProfile(), created.getWeightA(), created.getWeightB(),
                created.getHysteresisWindow());
        return created;
    }

    @Override
    public UserStrategy saveProfile(Long userId, String asset, AssetProfile profile,
                                     BigDecimal weightA, BigDecimal weightB, Integer hysteresisWindow) {
        BigDecimal finalWeightA = weightA != null ? weightA : defaultWeightA(profile);
        BigDecimal finalWeightB = weightB != null ? weightB : defaultWeightB(profile);
        Integer finalWindow = hysteresisWindow != null ? hysteresisWindow : defaultWindow(profile);

        validateBoundary(profile, finalWeightA, finalWeightB, finalWindow);

        UserStrategy existing = findExisting(userId, asset);
        UserStrategy target = existing != null ? existing : new UserStrategy();
        target.setUserId(userId);
        target.setAsset(asset);
        target.setAssetProfile(profile);
        target.setWeightA(finalWeightA);
        target.setWeightB(finalWeightB);
        target.setHysteresisWindow(finalWindow);

        if (existing != null) {
            userStrategyMapper.updateById(target);
        } else {
            userStrategyMapper.insert(target);
        }
        log.info("资产画像路由已保存：userId={}, asset={}, profile={}, weightA={}, weightB={}, hysteresisWindow={}",
                userId, asset, profile, finalWeightA, finalWeightB, finalWindow);
        return target;
    }

    @Override
    public AssetProfile inferDefaultProfile(String asset) {
        return CORE_ASSET_WHITELIST.contains(asset.toUpperCase()) ? AssetProfile.CORE : AssetProfile.MEME;
    }

    /**
     * 边界校验：拒绝跨画像混用参数。
     * CORE 拦截 weightA 过低（不能带 MEME 式的高抗洗盘权重）；
     * MEME 拦截 weightB 过低（不能带 CORE 式的高敏感度权重）；
     * 权重之和必须为1；迟滞窗口必须落在对应画像的合法区间内。
     */
    private void validateBoundary(AssetProfile profile, BigDecimal weightA, BigDecimal weightB, Integer hysteresisWindow) {
        BigDecimal sum = weightA.add(weightB);
        if (sum.subtract(BigDecimal.ONE).abs().compareTo(WEIGHT_SUM_TOLERANCE) > 0) {
            throw new BusinessException("weightA + weightB 必须约等于1，当前=" + sum);
        }

        if (profile == AssetProfile.CORE) {
            if (weightA.compareTo(new BigDecimal("0.5")) < 0) {
                throw new BusinessException("CORE画像要求敏感度优先，weightA不得低于0.5，拒绝混用MEME参数：当前weightA=" + weightA);
            }
            if (hysteresisWindow < CORE_WINDOW_MIN || hysteresisWindow > CORE_WINDOW_MAX) {
                throw new BusinessException("CORE画像迟滞窗口必须落在[" + CORE_WINDOW_MIN + "," + CORE_WINDOW_MAX
                        + "]区间内，拒绝混用：当前=" + hysteresisWindow);
            }
        } else {
            if (weightB.compareTo(new BigDecimal("0.5")) < 0) {
                throw new BusinessException("MEME画像要求安全逃顶优先，weightB不得低于0.5，拒绝混用CORE参数：当前weightB=" + weightB);
            }
            if (hysteresisWindow < MEME_WINDOW_MIN || hysteresisWindow > MEME_WINDOW_MAX) {
                throw new BusinessException("MEME画像迟滞窗口必须落在[" + MEME_WINDOW_MIN + "," + MEME_WINDOW_MAX
                        + "]区间内，拒绝混用：当前=" + hysteresisWindow);
            }
        }
    }

    private UserStrategy buildPreset(Long userId, String asset, AssetProfile profile) {
        UserStrategy strategy = new UserStrategy();
        strategy.setUserId(userId);
        strategy.setAsset(asset);
        strategy.setAssetProfile(profile);
        strategy.setWeightA(defaultWeightA(profile));
        strategy.setWeightB(defaultWeightB(profile));
        strategy.setHysteresisWindow(defaultWindow(profile));
        return strategy;
    }

    private BigDecimal defaultWeightA(AssetProfile profile) {
        return profile == AssetProfile.CORE ? CORE_WEIGHT_A : MEME_WEIGHT_A;
    }

    private BigDecimal defaultWeightB(AssetProfile profile) {
        return profile == AssetProfile.CORE ? CORE_WEIGHT_B : MEME_WEIGHT_B;
    }

    private int defaultWindow(AssetProfile profile) {
        return profile == AssetProfile.CORE ? CORE_HYSTERESIS_WINDOW : MEME_HYSTERESIS_WINDOW;
    }

    private UserStrategy findExisting(Long userId, String asset) {
        return userStrategyMapper.selectOne(
                Wrappers.<UserStrategy>lambdaQuery()
                        .eq(UserStrategy::getUserId, userId)
                        .eq(UserStrategy::getAsset, asset)
        );
    }
}
