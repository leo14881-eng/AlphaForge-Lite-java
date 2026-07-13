package com.alphaforge.execution.service;

import com.alphaforge.execution.dto.SignalRequest;
import com.alphaforge.execution.entity.Position;
import com.alphaforge.execution.entity.User;
import com.alphaforge.execution.enums.MarketState;
import com.alphaforge.execution.enums.UserStatus;
import com.alphaforge.execution.mapper.PositionMapper;
import com.alphaforge.execution.mapper.UserMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/**
 * 信号分发中心：接收全市场扫描信号后，将其广播给所有符合条件的租户，
 * 并逐一路由到 {@link OrderExecutionEngine} 执行实际的买入/卖出动作。
 * Python 策略端只感知"全市场"，不感知具体租户，租户级别的路由与容错完全由本服务承担。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SignalDispatchService {

    private final UserMapper userMapper;
    private final PositionMapper positionMapper;
    private final OrderExecutionEngine orderExecutionEngine;

    /**
     * 分发一条信号。
     *
     * @param signal 信号请求体
     */
    public void dispatch(SignalRequest signal) {
        String asset = signal.getAsset();
        double price = signal.getPrice().doubleValue();
        List<Long> targetUserIds = resolveTargetUserIds(signal.getTargetUserId());
        SignalContext context = new SignalContext(
                signal.getAverageVolume(), signal.getVotingWindowsConfirmed(), signal.getVotingWindowsTotal());

        if (targetUserIds.isEmpty()) {
            log.warn("信号分发中心未找到任何符合条件的活跃租户，本次信号被忽略：asset={}, state={}", asset, signal.getState());
            return;
        }

        switch (signal.getState()) {
            case DISCOVERY -> targetUserIds.forEach(userId ->
                    safeExecute(userId, asset, () -> orderExecutionEngine.executeBuy(userId, asset, price)));
            case EXIT -> targetUserIds.forEach(userId ->
                    safeExecute(userId, asset, () -> forceSell(userId, asset, price, context)));
            case RUNNING -> targetUserIds.forEach(userId ->
                    safeExecute(userId, asset, () -> syncRunningState(userId, asset)));
            case SLEEP -> log.debug("收到 SLEEP 状态信号，无需执行任何持仓动作：asset={}", asset);
        }
    }

    /**
     * EXIT 信号：无条件启动最高优先级自动卖出，只要该用户在该标的上仍有持仓即执行，
     * 不受当前 state 字段限制（哪怕状态机因异常未及时流转到 RUNNING，也必须清仓）。
     */
    private void forceSell(Long userId, String asset, double price, SignalContext context) {
        Position position = findOpenPosition(userId, asset);
        if (position == null) {
            log.debug("EXIT信号：用户当前无持仓，无需卖出：userId={}, asset={}", userId, asset);
            return;
        }
        orderExecutionEngine.executeSell(userId, asset, price, position, context);
    }

    /**
     * RUNNING 信号：标的已进入正常运行阶段，若用户存在对应持仓则同步状态机状态展示，不触发资金变更。
     */
    private void syncRunningState(Long userId, String asset) {
        Position position = findOpenPosition(userId, asset);
        if (position == null) {
            return;
        }
        if (position.getState() != MarketState.RUNNING) {
            position.setState(MarketState.RUNNING);
            positionMapper.updateById(position);
        }
    }

    /**
     * 查询用户在指定标的下当前持有数量大于0的持仓行（无论模拟盘还是实盘）。
     */
    private Position findOpenPosition(Long userId, String asset) {
        return positionMapper.selectOne(
                Wrappers.<Position>lambdaQuery()
                        .eq(Position::getUserId, userId)
                        .eq(Position::getAsset, asset)
                        .gt(Position::getQuantity, BigDecimal.ZERO)
                        .last("LIMIT 1")
        );
    }

    /**
     * 解析本次信号的目标租户列表：指定了 targetUserId 则只路由给该用户，
     * 否则广播给平台所有 ACTIVE 状态的租户。
     */
    private List<Long> resolveTargetUserIds(Long targetUserId) {
        if (targetUserId != null) {
            return List.of(targetUserId);
        }
        return userMapper.selectList(
                Wrappers.<User>lambdaQuery().eq(User::getStatus, UserStatus.ACTIVE)
        ).stream().map(User::getId).toList();
    }

    /**
     * 单租户执行异常隔离：一个用户的下单失败（如余额不足、API密钥失效）不应影响
     * 同一批次内其他用户的正常执行，异常仅记录日志，不向上抛出。
     */
    private void safeExecute(Long userId, String asset, Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            log.error("信号执行失败，已隔离本次异常，不影响其他租户：userId={}, asset={}, error={}",
                    userId, asset, e.getMessage(), e);
        }
    }
}
