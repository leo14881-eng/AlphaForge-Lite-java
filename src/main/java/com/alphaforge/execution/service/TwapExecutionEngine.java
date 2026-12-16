package com.alphaforge.execution.service;

import com.alphaforge.execution.config.TwapProperties;
import com.alphaforge.execution.entity.Position;
import com.alphaforge.execution.entity.UserApiKey;
import com.alphaforge.execution.enums.MarketState;
import com.alphaforge.execution.enums.TradeMode;
import com.alphaforge.execution.exception.BusinessException;
import com.alphaforge.execution.mapper.PositionMapper;
import com.alphaforge.execution.mapper.UserApiKeyMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/**
 * TWAP（时间加权平均）拆单执行引擎。
 *
 * 策略研发层（Python）仅基于日线级 OHLCV 数据做出判定，无法评估微观盘口的买卖单深度与突发踩踏风险；
 * 因此执行端收到日线级卖出信号（EXIT）后，严禁在 REAL_PLAY 模式下直接挂单一笔大额市价单或单一限价单，
 * 必须按资产过去24小时平均成交量将订单切碎为 N 个子订单，在 5-15 分钟的滚动窗口内分批滑入市场，
 * 在执行层对冲研发层缺乏微观流动性数据的物理限制。
 *
 * SIMULATION 模式不存在真实市场冲击问题，不走本引擎，由 {@link OrderExecutionEngine} 同步即时虚拟成交。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TwapExecutionEngine {

    private static final int AMOUNT_SCALE = OrderExecutionEngine.AMOUNT_SCALE;
    private static final String QUOTE_ASSET = "USDT";

    /** 收尾看门狗相对执行窗口的宽限时间：超过"窗口时长+此宽限"仍未收尾，判定为异常卡死并强制自愈 */
    private static final long WATCHDOG_GRACE_MILLIS = 2 * 60_000L;

    private final PositionMapper positionMapper;
    private final UserApiKeyMapper userApiKeyMapper;
    private final BinanceOrderGateway binanceOrderGateway;
    private final PnLAuditor pnlAuditor;
    private final TwapProperties twapProperties;
    private final TradeLockRegistry tradeLockRegistry;

    /**
     * 拆单调度线程池：守护线程，不阻塞应用关闭；固定4个线程即可覆盖同一时刻多个租户/标的并行拆单的场景。
     */
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "twap-sell-scheduler");
        thread.setDaemon(true);
        return thread;
    });

    /**
     * "用户+资产"维度的 TWAP 在途标记：防止同一持仓的清仓任务尚未结束时，
     * 重复的 EXIT 信号再次发起一轮新的拆单（会导致超卖）。
     */
    private final ConcurrentHashMap<String, Boolean> inFlight = new ConcurrentHashMap<>();

    @PreDestroy
    public void shutdown() {
        scheduler.shutdown();
    }

    /**
     * 发起一次 TWAP 拆单清仓（异步，立即返回，不阻塞调用方线程）。
     *
     * @param userId         用户ID
     * @param asset          资产标的代码
     * @param position       待清仓的持仓记录（调用方需已确认 quantity > 0）
     * @param referencePrice 触发清仓时的参考市场价，作为子订单执行失败时的兜底计价
     * @param context        信号上下文（携带24小时平均成交量与投票共振窗体数）
     */
    public void executeSellWithTwap(Long userId, String asset, Position position,
                                     BigDecimal referencePrice, SignalContext context) {
        String key = userId + ":" + asset;
        if (inFlight.putIfAbsent(key, Boolean.TRUE) != null) {
            log.warn("TWAP清仓任务正在进行中，忽略本次重复EXIT信号：userId={}, asset={}", userId, asset);
            return;
        }

        UserApiKey apiKey;
        try {
            apiKey = requireActiveApiKey(userId);
        } catch (RuntimeException e) {
            inFlight.remove(key);
            throw e;
        }

        BigDecimal totalQuantity = position.getQuantity();
        int sliceCount = computeSliceCount(totalQuantity, context.averageVolume24h());
        long windowMillis = computeWindowMillis(sliceCount);
        long intervalMillis = sliceCount <= 1 ? 0 : windowMillis / sliceCount;

        log.warn("研发层日线级信号缺乏微观盘口深度，EXIT卖出严禁一把梭市价单：启动TWAP拆单，"
                        + "userId={}, asset={}, totalQuantity={}, sliceCount={}, windowMillis={}, voting_streak={}",
                userId, asset, totalQuantity, sliceCount, windowMillis, context.votingStreakLabel());

        List<Fill> fills = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger remaining = new AtomicInteger(sliceCount);
        BigDecimal sliceQty = totalQuantity.divide(BigDecimal.valueOf(sliceCount), AMOUNT_SCALE, RoundingMode.DOWN);

        for (int i = 0; i < sliceCount; i++) {
            boolean isLast = i == sliceCount - 1;
            BigDecimal qty = isLast
                    ? totalQuantity.subtract(sliceQty.multiply(BigDecimal.valueOf(sliceCount - 1)))
                    : sliceQty;
            long delay = (long) i * intervalMillis;
            scheduler.schedule(
                    () -> executeSlice(userId, asset, apiKey, qty, referencePrice, fills, remaining, position, key, context),
                    delay, TimeUnit.MILLISECONDS);
        }

        // 收尾看门狗：正常情况下最后一个切片成交会触发 finalizeTwapSell 并清除 inFlight 标记；
        // 若因异常（子订单方法抛出未捕获错误、调度线程池被拒绝执行等）导致 remaining 永远减不到0，
        // 在"预期窗口时长 + 宽限期"后强制自愈，避免该用户该资产的仓位永久卡死、再也接收不了EXIT信号。
        scheduler.schedule(() -> watchdogSelfHeal(userId, asset, key, remaining),
                windowMillis + WATCHDOG_GRACE_MILLIS, TimeUnit.MILLISECONDS);
    }

    /**
     * 执行单个 TWAP 子订单；全部子订单完成后触发一次性收尾（持仓清零 + 收益审计）。
     */
    private void executeSlice(Long userId, String asset, UserApiKey apiKey, BigDecimal qty, BigDecimal referencePrice,
                               List<Fill> fills, AtomicInteger remaining, Position position, String inFlightKey,
                               SignalContext context) {
        try {
            BinanceOrderGateway.OrderFillResult result =
                    binanceOrderGateway.placeMarketOrder(apiKey, asset + QUOTE_ASSET, "SELL", qty, false);
            BigDecimal executedQty = result == null || result.executedQty() == null ? BigDecimal.ZERO : result.executedQty();
            if (executedQty.compareTo(qty) < 0) {
                log.error("TWAP子订单未全部成交，未成交部分保留在持仓中：userId={}, asset={}, 委托={}, 成交={}",
                        userId, asset, qty, executedQty);
            }
            if (executedQty.compareTo(BigDecimal.ZERO) > 0) {
                fills.add(new Fill(executedQty, result.avgPrice(referencePrice)));
            }
        } catch (Exception e) {
            // 子订单失败 = 这部分数量没有卖出去，绝不能按参考价"兜底记账"成已成交：
            // 否则持仓会被清零、收益流水凭空捏造，而真实账户里的币仍然在。
            log.error("TWAP子订单执行失败，该切片数量保留在持仓中待人工核对/重新清仓：userId={}, asset={}, qty={}",
                    userId, asset, qty, e);
        } finally {
            if (remaining.decrementAndGet() == 0) {
                finalizeTwapSell(userId, asset, position, fills, referencePrice, inFlightKey, context);
            }
        }
    }

    /**
     * 全部切片成交完毕后的收尾：计算成交量加权平均价（VWAP），完成收益审计并清空持仓。
     */
    private void finalizeTwapSell(Long userId, String asset, Position position, List<Fill> fills,
                                   BigDecimal referencePrice, String inFlightKey, SignalContext context) {
        ReentrantLock lock = tradeLockRegistry.resolveLock(userId, asset);
        lock.lock();
        try {
            // 看门狗可能已经先一步自愈过（inFlight被提前清除），此处若发现标记已不存在，说明本次收尾已判定为异常，
            // 为避免和看门狗的自愈路径重复处理同一笔持仓，直接跳过正常收尾逻辑
            if (!inFlight.containsKey(inFlightKey)) {
                log.warn("TWAP收尾时发现看门狗已先行自愈本次清仓任务，跳过重复收尾：userId={}, asset={}", userId, asset);
                return;
            }

            BigDecimal totalQty = fills.stream().map(Fill::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal totalAmount = fills.stream()
                    .map(f -> f.quantity().multiply(f.price()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal vwap = totalQty.compareTo(BigDecimal.ZERO) > 0
                    ? totalAmount.divide(totalQty, AMOUNT_SCALE, RoundingMode.HALF_UP)
                    : referencePrice;

            BigDecimal residualQty = position.getQuantity().subtract(totalQty);
            if (residualQty.compareTo(BigDecimal.ZERO) < 0) {
                residualQty = BigDecimal.ZERO;
            }

            if (totalQty.compareTo(BigDecimal.ZERO) > 0) {
                var auditResult = pnlAuditor.auditAndRecord(userId, asset, position.getCreatedTime(), LocalDateTime.now(),
                        position.getAvgPrice(), vwap, totalQty, TradeMode.REAL_PLAY,
                        context.votingWindowsConfirmed(), context.votingWindowsTotal());
                log.info("TWAP拆单成交收尾：userId={}, asset={}, 成交切片数={}, 成交数量={}, VWAP={}, netProfit={} USDT, voting_streak={}",
                        userId, asset, fills.size(), totalQty, vwap, auditResult.getNetProfit(), context.votingStreakLabel());
            }

            if (residualQty.compareTo(BigDecimal.ZERO) > 0) {
                // 有切片失败/部分成交：只扣减真实卖出的数量，剩余数量和原持仓均价保留，等待下一次 EXIT 或人工处理
                position.setQuantity(residualQty);
                positionMapper.updateById(position);
                log.error("TWAP拆单清仓未完全成交，剩余持仓已保留，请人工核对：userId={}, asset={}, 剩余数量={}",
                        userId, asset, residualQty);
            } else {
                position.setQuantity(BigDecimal.ZERO);
                position.setAvgPrice(BigDecimal.ZERO);
                position.setState(MarketState.SLEEP);
                positionMapper.updateById(position);
            }
        } finally {
            lock.unlock();
            inFlight.remove(inFlightKey);
        }
    }

    /**
     * 收尾看门狗：修复"锁真空期"内若收尾回调因异常从未触发，inFlight 标记会永久卡住该仓位的缺陷。
     * 到期发现任务仍在途（remaining未归零）时，只强制清除 inFlight 标记以恢复该仓位对新EXIT信号的响应能力，
     * 不代为猜测部分成交结果、不擅自清空持仓或写入收益流水——留给运维人工核对真实成交情况后处理，
     * 避免自愈逻辑本身引入错误的资金记账。
     */
    private void watchdogSelfHeal(Long userId, String asset, String inFlightKey, AtomicInteger remaining) {
        if (remaining.get() > 0 && inFlight.remove(inFlightKey) != null) {
            log.error("TWAP拆单清仓超时未收尾（可能存在子订单异常挂起），看门狗强制自愈并解除仓位锁死，"
                            + "但未清空持仓/未写入收益流水，请人工核对真实成交情况：userId={}, asset={}, 剩余未完成切片={}",
                    userId, asset, remaining.get());
        }
    }

    /**
     * 计算拆单切片数：目标是让单笔切片数量不超过24小时平均成交量的 {@link TwapProperties#getMaxParticipationRatio()}，
     * 并约束在 [minSlices, maxSlices] 区间内；均量缺失时保守取最小切片数。
     */
    private int computeSliceCount(BigDecimal totalQuantity, BigDecimal averageVolume24h) {
        if (averageVolume24h == null || averageVolume24h.compareTo(BigDecimal.ZERO) <= 0) {
            return twapProperties.getMinSlices();
        }
        BigDecimal maxPerSlice = averageVolume24h.multiply(twapProperties.getMaxParticipationRatio());
        if (maxPerSlice.compareTo(BigDecimal.ZERO) <= 0) {
            return twapProperties.getMinSlices();
        }
        int estimated = totalQuantity.divide(maxPerSlice, 0, RoundingMode.UP).intValue();
        return Math.min(Math.max(estimated, twapProperties.getMinSlices()), twapProperties.getMaxSlices());
    }

    /**
     * 根据切片数在 [windowMinMinutes, windowMaxMinutes] 区间内线性插值出本次拆单的执行窗口时长。
     */
    private long computeWindowMillis(int sliceCount) {
        int span = twapProperties.getMaxSlices() - twapProperties.getMinSlices();
        double ratio = span <= 0 ? 0 : (double) (sliceCount - twapProperties.getMinSlices()) / span;
        long windowMinutes = twapProperties.getWindowMinMinutes()
                + Math.round(ratio * (twapProperties.getWindowMaxMinutes() - twapProperties.getWindowMinMinutes()));
        return windowMinutes * 60_000L;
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
     * 单个子订单的成交结果（数量、成交价）。
     */
    private record Fill(BigDecimal quantity, BigDecimal price) {
    }
}
