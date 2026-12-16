package com.alphaforge.execution.service;

import com.alphaforge.execution.config.TradeProperties;
import com.alphaforge.execution.entity.Position;
import com.alphaforge.execution.entity.User;
import com.alphaforge.execution.entity.UserApiKey;
import com.alphaforge.execution.entity.UserStrategy;
import com.alphaforge.execution.enums.MarketState;
import com.alphaforge.execution.enums.TradeMode;
import com.alphaforge.execution.enums.UserStatus;
import com.alphaforge.execution.exception.BusinessException;
import com.alphaforge.execution.mapper.PositionMapper;
import com.alphaforge.execution.mapper.UserApiKeyMapper;
import com.alphaforge.execution.mapper.UserMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 模拟/实盘双模交易执行引擎。
 * 这是整个执行服务的并发核心：所有针对"用户+资产"维度的持仓与资产变更操作，
 * 都必须先获取 {@link TradeLockRegistry} 提供的细粒度锁，避免同一标的的
 * 并发信号（如 DISCOVERY 与 EXIT 几乎同时到达）造成持仓状态错乱或资金重复扣减。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderExecutionEngine {

    static final int AMOUNT_SCALE = 8;
    private static final String QUOTE_ASSET = "USDT";

    private final PositionMapper positionMapper;
    private final UserMapper userMapper;
    private final UserApiKeyMapper userApiKeyMapper;
    private final BinanceAccountService binanceAccountService;
    private final BinanceOrderGateway binanceOrderGateway;
    private final PnLAuditor pnlAuditor;
    private final TradeProperties tradeProperties;
    private final TradeLockRegistry tradeLockRegistry;
    private final TwapExecutionEngine twapExecutionEngine;
    private final StrategyProfileService strategyProfileService;

    /**
     * 执行买入建仓。收到 DISCOVERY 信号时由信号分发中心调用。
     *
     * @param userId       用户ID
     * @param asset        资产标的代码
     * @param currentPrice 当前实时市场价（来自 Python 策略端推送）
     */
    public void executeBuy(Long userId, String asset, double currentPrice) {
        ReentrantLock lock = tradeLockRegistry.resolveLock(userId, asset);
        lock.lock();
        try {
            User user = userMapper.selectById(userId);
            if (user == null) {
                throw new BusinessException("用户不存在：userId=" + userId);
            }
            if (user.getStatus() != UserStatus.ACTIVE) {
                log.warn("用户账户非激活状态，跳过买入：userId={}, status={}", userId, user.getStatus());
                return;
            }

            TradeMode mode = user.getTradeMode();
            BigDecimal price = BigDecimal.valueOf(currentPrice);

            Position existing = findPosition(userId, asset, mode);
            if (existing != null && existing.getQuantity().compareTo(BigDecimal.ZERO) > 0) {
                log.warn("用户已持有该标的仓位，跳过重复买入：userId={}, asset={}, quantity={}",
                        userId, asset, existing.getQuantity());
                return;
            }

            // 资产画像标签路由：建仓前必须解析/初始化该"用户+资产"的CORE/MEME参数画像，
            // 不同画像对应互斥的敏感度/抗洗盘参数，此处只做路由解析与审计记录，不参与本引擎的下单决策
            UserStrategy strategy = strategyProfileService.resolveOrInitProfile(
                    userId, asset, strategyProfileService.inferDefaultProfile(asset));
            log.info("建仓已挂载资产画像：userId={}, asset={}, profile={}, weightA={}, weightB={}, hysteresisWindow={}",
                    userId, asset, strategy.getAssetProfile(), strategy.getWeightA(), strategy.getWeightB(),
                    strategy.getHysteresisWindow());

            if (mode == TradeMode.SIMULATION) {
                buySimulation(userId, asset, price, existing);
            } else {
                buyRealPlay(userId, asset, price, existing);
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * 执行卖出清仓（不携带信号上下文的兼容重载，TWAP拆单退化为默认最小切片数，投票共振数据记为N/A）。
     * 收到 EXIT 信号时由信号分发中心以最高优先级无条件调用。
     *
     * @param userId       用户ID
     * @param asset        资产标的代码
     * @param currentPrice 当前实时市场价
     * @param position     待清仓的持仓记录（由调用方查库传入，避免引擎内部重复查询）
     */
    public void executeSell(Long userId, String asset, double currentPrice, Position position) {
        executeSell(userId, asset, currentPrice, position, SignalContext.empty());
    }

    /**
     * 执行卖出清仓（增强重载，携带信号上下文：24小时平均成交量驱动TWAP精确定切片数，
     * 投票共振窗体数用于PnLAuditor的强制审计记录）。
     *
     * @param userId       用户ID
     * @param asset        资产标的代码
     * @param currentPrice 当前实时市场价
     * @param position     待清仓的持仓记录
     * @param context      信号上下文（可用 {@link SignalContext#empty()} 兜底）
     */
    public void executeSell(Long userId, String asset, double currentPrice, Position position, SignalContext context) {
        ReentrantLock lock = tradeLockRegistry.resolveLock(userId, asset);
        lock.lock();
        try {
            // 调用方传入的 position 是在拿锁之前查出来的快照：两条并发/重复的 EXIT 信号会各自拿到
            // 同一份 quantity>0 的快照，第一条清仓后第二条若仍按快照执行，会重复卖出、重复回款。
            // 因此拿到锁之后必须按主键重新读取最新持仓再判断。
            if (position != null && position.getId() != null) {
                position = positionMapper.selectById(position.getId());
            }
            if (position == null || position.getQuantity() == null
                    || position.getQuantity().compareTo(BigDecimal.ZERO) <= 0) {
                log.warn("用户当前无可平仓位，跳过卖出：userId={}, asset={}", userId, asset);
                return;
            }

            TradeMode mode = position.getTradeMode();
            BigDecimal price = BigDecimal.valueOf(currentPrice);

            if (mode == TradeMode.REAL_PLAY) {
                // 实盘链路严禁一把梭市价单：委托给 TwapExecutionEngine 异步拆单执行，
                // 该方法立即返回，不阻塞信号处理线程；清仓收尾（含释放本锁）由 TWAP 引擎在全部切片成交后完成。
                twapExecutionEngine.executeSellWithTwap(userId, asset, position, price, context);
                return;
            }

            // SIMULATION：本地虚拟撮合，单笔即时全额成交
            sellSimulationAndFinalize(userId, asset, position, price, context);
        } finally {
            lock.unlock();
        }
    }

    /**
     * 模拟盘卖出并完成收益审计与持仓清零（同步、即时成交）。
     */
    private void sellSimulationAndFinalize(Long userId, String asset, Position position, BigDecimal price,
                                            SignalContext context) {
        BigDecimal sellQuantity = position.getQuantity();
        BigDecimal buyPrice = position.getAvgPrice();
        LocalDateTime buyTime = position.getCreatedTime();
        LocalDateTime sellTime = LocalDateTime.now();

        var auditResult = pnlAuditor.auditAndRecord(userId, asset, buyTime, sellTime,
                buyPrice, price, sellQuantity, TradeMode.SIMULATION,
                context.votingWindowsConfirmed(), context.votingWindowsTotal());

        // 按"卖出金额 - 手续费"净额回补虚拟账户余额
        BigDecimal netCredit = auditResult.getSellPrice().multiply(auditResult.getQuantity())
                .subtract(auditResult.getFeeAmount())
                .setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);
        binanceAccountService.increaseVirtualBalance(userId, netCredit);

        clearPosition(position);
        log.info("模拟盘清仓完成：userId={}, asset={}, quantity={}, netProfit={} USDT",
                userId, asset, sellQuantity, auditResult.getNetProfit());
    }

    /**
     * 清空持仓，状态回归 SLEEP，等待下一次 DISCOVERY 信号。
     */
    void clearPosition(Position position) {
        position.setQuantity(BigDecimal.ZERO);
        position.setAvgPrice(BigDecimal.ZERO);
        position.setState(MarketState.SLEEP);
        positionMapper.updateById(position);
    }

    Position findPosition(Long userId, String asset, TradeMode mode) {
        return positionMapper.selectOne(
                Wrappers.<Position>lambdaQuery()
                        .eq(Position::getUserId, userId)
                        .eq(Position::getAsset, asset)
                        .eq(Position::getTradeMode, mode)
        );
    }

    // ------------------------------------------------------------------
    // SIMULATION 模拟盘链路：本地虚拟撮合，不发起任何真实网络下单请求
    // ------------------------------------------------------------------

    private void buySimulation(Long userId, String asset, BigDecimal price, Position existing) {
        BigDecimal balance = binanceAccountService.getVirtualUsdtBalance(userId);
        BigDecimal buyAmount = balance.multiply(tradeProperties.getBuyRatio()).setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);
        if (buyAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("虚拟账户可用余额不足，无法建仓：userId=" + userId + ", balance=" + balance);
        }

        BigDecimal quantity = buyAmount.divide(price, AMOUNT_SCALE, RoundingMode.HALF_UP);

        // 虚拟撮合：直接扣除虚拟账户 USDT
        binanceAccountService.deductVirtualBalance(userId, buyAmount);

        upsertPosition(userId, asset, TradeMode.SIMULATION, price, quantity, existing);
        log.info("模拟盘建仓完成：userId={}, asset={}, price={}, quantity={}, 花费={} USDT",
                userId, asset, price, quantity, buyAmount);
    }

    // ------------------------------------------------------------------
    // REAL_PLAY 实盘链路：通过 BinanceOrderGateway 预留币安现货 REST 下单接口
    // ------------------------------------------------------------------

    private void buyRealPlay(Long userId, String asset, BigDecimal price, Position existing) {
        UserApiKey apiKey = requireActiveApiKey(userId);
        // 只能动用可用余额（free），locked 部分已被挂单占用
        BigDecimal walletBalance = binanceAccountService.getRealWalletUsdtFreeBalance(userId);
        BigDecimal buyAmount = walletBalance.multiply(tradeProperties.getBuyRatio()).setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);
        if (buyAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("实盘钱包可用余额不足，无法建仓：userId=" + userId + ", balance=" + walletBalance);
        }

        // 买入不涉及市场冲击对抗需求（做多方向的建仓在策略研发端已有独立的敏感度控制），
        // 以 quoteOrderQty（花费的 USDT 金额）方式一次性市价买入，避免精度换算误差
        BinanceOrderGateway.OrderFillResult response =
                binanceOrderGateway.placeMarketOrder(apiKey, asset + QUOTE_ASSET, "BUY", buyAmount, true);

        BigDecimal avgPrice = response.avgPrice(price);
        upsertPosition(userId, asset, TradeMode.REAL_PLAY, avgPrice, response.executedQty(), existing);
        log.info("实盘建仓订单已提交：userId={}, asset={}, orderId={}, avgPrice={}, executedQty={}",
                userId, asset, response.orderId(), avgPrice, response.executedQty());
    }

    private UserApiKey requireActiveApiKey(Long userId) {
        UserApiKey apiKey = userApiKeyMapper.selectOne(
                Wrappers.<UserApiKey>lambdaQuery()
                        .eq(UserApiKey::getUserId, userId)
                        .eq(UserApiKey::getIsActive, true)
                        .last("LIMIT 1")
        );
        if (apiKey == null) {
            throw new BusinessException("用户尚未配置有效的币安实盘API密钥：userId=" + userId);
        }
        return apiKey;
    }

    /**
     * 新建或复用持仓行：由于 positions 表对 (user_id, asset, trade_mode) 建立了唯一约束，
     * 同一用户同一标的的历次建仓复用同一行记录，而非每次都插入新行。
     */
    private void upsertPosition(Long userId, String asset, TradeMode mode, BigDecimal avgPrice,
                                 BigDecimal quantity, Position existing) {
        if (existing != null) {
            // 持仓行按 (user_id, asset, trade_mode) 复用，created_time 是卖出时 order_history.buy_time 的来源，
            // 新一轮建仓必须重置为本轮建仓时间，否则 buy_time 会一直停留在该标的历史上第一次建仓的时间
            existing.setCreatedTime(LocalDateTime.now());
            existing.setAvgPrice(avgPrice.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP));
            existing.setQuantity(quantity.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP));
            existing.setState(MarketState.RUNNING);
            positionMapper.updateById(existing);
            return;
        }
        Position position = new Position();
        position.setUserId(userId);
        position.setAsset(asset);
        position.setAvgPrice(avgPrice.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP));
        position.setQuantity(quantity.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP));
        position.setState(MarketState.RUNNING);
        position.setTradeMode(mode);
        positionMapper.insert(position);
    }
}
