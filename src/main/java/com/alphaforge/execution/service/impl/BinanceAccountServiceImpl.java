package com.alphaforge.execution.service.impl;

import com.alphaforge.execution.config.BinanceProperties;
import com.alphaforge.execution.entity.Position;
import com.alphaforge.execution.entity.UserApiKey;
import com.alphaforge.execution.entity.UserVirtualAccount;
import com.alphaforge.execution.enums.TradeMode;
import com.alphaforge.execution.exception.BusinessException;
import com.alphaforge.execution.mapper.PositionMapper;
import com.alphaforge.execution.mapper.UserApiKeyMapper;
import com.alphaforge.execution.mapper.UserVirtualAccountMapper;
import com.alphaforge.execution.service.BinanceAccountService;
import com.alphaforge.execution.service.CryptoService;
import com.alphaforge.execution.util.BinanceSignatureUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

/**
 * 币安账户对账服务实现。
 * SIMULATION 链路：完全基于本地数据库（user_virtual_account + positions）计算，不发起任何网络请求。
 * REAL_PLAY 链路：对接币安现货账户 REST 接口（预留），使用用户加密存储的 API 密钥进行 HMAC-SHA256 签名请求。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BinanceAccountServiceImpl implements BinanceAccountService {

    private final UserVirtualAccountMapper userVirtualAccountMapper;
    private final PositionMapper positionMapper;
    private final UserApiKeyMapper userApiKeyMapper;
    private final CryptoService cryptoService;
    private final BinanceProperties binanceProperties;

    private final RestClient restClient = RestClient.create();

    @Override
    public BigDecimal getTotalAssetUsdt(Long userId, TradeMode mode) {
        return getTotalAssetUsdt(userId, mode, Map.of());
    }

    @Override
    public BigDecimal getTotalAssetUsdt(Long userId, TradeMode mode, Map<String, BigDecimal> latestPriceMap) {
        if (mode == TradeMode.REAL_PLAY) {
            // 实盘模式：真实钱包余额本身已包含全部资产折算，直接返回币安接口计算结果
            return getRealWalletUsdtBalance(userId);
        }

        // 模拟盘模式：总资产 = 虚拟账户可用余额 + 持仓市值（优先使用实时行情价，缺失时退化为持仓均价）
        BigDecimal balance = getVirtualUsdtBalance(userId);
        List<Position> positions = positionMapper.selectList(
                Wrappers.<Position>lambdaQuery()
                        .eq(Position::getUserId, userId)
                        .eq(Position::getTradeMode, TradeMode.SIMULATION)
                        .gt(Position::getQuantity, BigDecimal.ZERO)
        );

        BigDecimal positionMarketValue = BigDecimal.ZERO;
        for (Position position : positions) {
            BigDecimal price = latestPriceMap.getOrDefault(position.getAsset(), position.getAvgPrice());
            positionMarketValue = positionMarketValue.add(position.getQuantity().multiply(price));
        }
        return balance.add(positionMarketValue).setScale(8, RoundingMode.HALF_UP);
    }

    @Override
    public BigDecimal getVirtualUsdtBalance(Long userId) {
        UserVirtualAccount account = getOrInitVirtualAccount(userId);
        return account.getUsdtBalance();
    }

    @Override
    public void deductVirtualBalance(Long userId, BigDecimal amount) {
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("扣减金额必须大于0");
        }
        UserVirtualAccount account = getOrInitVirtualAccount(userId);
        if (account.getUsdtBalance().compareTo(amount) < 0) {
            throw new BusinessException("虚拟账户余额不足，当前余额：" + account.getUsdtBalance() + "，需扣减：" + amount);
        }
        account.setUsdtBalance(account.getUsdtBalance().subtract(amount));
        userVirtualAccountMapper.updateById(account);
    }

    @Override
    public void increaseVirtualBalance(Long userId, BigDecimal amount) {
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("增加金额必须大于0");
        }
        UserVirtualAccount account = getOrInitVirtualAccount(userId);
        account.setUsdtBalance(account.getUsdtBalance().add(amount));
        userVirtualAccountMapper.updateById(account);
    }

    @Override
    public BigDecimal getRealWalletUsdtBalance(Long userId) {
        UserApiKey apiKey = userApiKeyMapper.selectOne(
                Wrappers.<UserApiKey>lambdaQuery()
                        .eq(UserApiKey::getUserId, userId)
                        .eq(UserApiKey::getIsActive, true)
                        .last("LIMIT 1")
        );
        if (apiKey == null) {
            throw new BusinessException("用户尚未配置有效的币安实盘API密钥，无法查询真实钱包资产");
        }

        String secretKey = cryptoService.decrypt(apiKey.getBinanceSecretKeyEnc());
        long timestamp = System.currentTimeMillis();
        String queryString = "timestamp=" + timestamp + "&recvWindow=" + binanceProperties.getRecvWindow();
        String signature = BinanceSignatureUtil.sign(queryString, secretKey);

        // 预留：币安现货账户信息接口 GET /api/v3/account，实盘联调阶段接入真实网络环境后即可直接生效
        BinanceAccountResponse response = restClient.get()
                .uri(binanceProperties.getRestBaseUrl() + "/api/v3/account?" + queryString + "&signature=" + signature)
                .header("X-MBX-APIKEY", apiKey.getBinanceApiKey())
                .retrieve()
                .body(BinanceAccountResponse.class);

        if (response == null || response.balances() == null) {
            throw new BusinessException("查询币安真实钱包资产失败：接口无响应");
        }

        return response.balances().stream()
                .filter(b -> "USDT".equalsIgnoreCase(b.asset()))
                .map(b -> b.free().add(b.locked()))
                .findFirst()
                .orElse(BigDecimal.ZERO);
    }

    /**
     * 获取或初始化用户虚拟账户；首次访问时自动开户并赠送初始模拟资金，避免新用户空账户报错。
     */
    private UserVirtualAccount getOrInitVirtualAccount(Long userId) {
        UserVirtualAccount account = userVirtualAccountMapper.selectOne(
                Wrappers.<UserVirtualAccount>lambdaQuery().eq(UserVirtualAccount::getUserId, userId)
        );
        if (account != null) {
            return account;
        }
        UserVirtualAccount fresh = new UserVirtualAccount();
        fresh.setUserId(userId);
        fresh.setUsdtBalance(new BigDecimal("10000"));
        fresh.setFrozenBalance(BigDecimal.ZERO);
        userVirtualAccountMapper.insert(fresh);
        return fresh;
    }

    /**
     * 币安 /api/v3/account 响应体的最小化映射（预留，仅解析本服务需要的字段）。
     */
    private record BinanceAccountResponse(List<BinanceBalance> balances) {
    }

    private record BinanceBalance(String asset, BigDecimal free, BigDecimal locked) {
    }
}
