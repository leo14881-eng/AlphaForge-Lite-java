package com.alphaforge.execution.service;

import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 全局并发锁注册表：锁粒度精确到"用户+资产"维度，供 {@link OrderExecutionEngine} 与
 * {@link TwapExecutionEngine} 共同复用，确保同一用户同一标的的持仓变更（无论是即时成交还是
 * TWAP 拆单跨越多个调度周期）在任意时刻都只有一个执行路径在操作，杜绝状态错乱。
 */
@Component
public class TradeLockRegistry {

    private final ConcurrentHashMap<String, ReentrantLock> lockRegistry = new ConcurrentHashMap<>();

    /**
     * 获取指定用户+资产维度的锁对象；不存在则原子创建。
     */
    public ReentrantLock resolveLock(Long userId, String asset) {
        return lockRegistry.computeIfAbsent(userId + ":" + asset, key -> new ReentrantLock());
    }
}
