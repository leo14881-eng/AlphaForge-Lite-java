package com.alphaforge.execution.service;

import com.alphaforge.execution.config.TradeProperties;
import com.alphaforge.execution.entity.OrderHistory;
import com.alphaforge.execution.entity.Position;
import com.alphaforge.execution.entity.User;
import com.alphaforge.execution.entity.UserApiKey;
import com.alphaforge.execution.entity.UserStrategy;
import com.alphaforge.execution.enums.MarketState;
import com.alphaforge.execution.enums.TradeMode;
import com.alphaforge.execution.enums.UserStatus;
import com.alphaforge.execution.mapper.PositionMapper;
import com.alphaforge.execution.mapper.UserApiKeyMapper;
import com.alphaforge.execution.mapper.UserMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderExecutionEngineTest {

    private PositionMapper positionMapper;
    private UserMapper userMapper;
    private BinanceAccountService accountService;
    private PnLAuditor pnlAuditor;
    private StrategyProfileService strategyProfileService;
    private OrderExecutionEngine engine;

    @BeforeAll
    static void initTableInfo() {
        TestTableInfo.init(Position.class, UserApiKey.class);
    }

    @BeforeEach
    void setUp() {
        positionMapper = mock(PositionMapper.class);
        userMapper = mock(UserMapper.class);
        accountService = mock(BinanceAccountService.class);
        pnlAuditor = mock(PnLAuditor.class);
        strategyProfileService = mock(StrategyProfileService.class);
        engine = new OrderExecutionEngine(positionMapper, userMapper, mock(UserApiKeyMapper.class), accountService,
                mock(BinanceOrderGateway.class), pnlAuditor, new TradeProperties(), new TradeLockRegistry(),
                mock(TwapExecutionEngine.class), strategyProfileService);
    }

    private static Position openPosition(BigDecimal qty) {
        Position p = new Position();
        p.setId(1L);
        p.setUserId(7L);
        p.setAsset("SOL");
        p.setQuantity(qty);
        p.setAvgPrice(new BigDecimal("100"));
        p.setState(MarketState.RUNNING);
        p.setTradeMode(TradeMode.SIMULATION);
        p.setCreatedTime(LocalDateTime.now().minusDays(3));
        return p;
    }

    @Test
    void duplicateExitWithStaleSnapshotDoesNotSellTwice() {
        // 两条重复 EXIT 信号在拿锁前各自查到了同一份 quantity>0 的持仓快照
        Position staleSnapshot = openPosition(new BigDecimal("2"));
        // 拿锁后重新读库：第一次还有持仓，第二次已被第一条信号清仓
        when(positionMapper.selectById(1L)).thenReturn(openPosition(new BigDecimal("2")), openPosition(BigDecimal.ZERO));
        OrderHistory audit = new OrderHistory();
        audit.setSellPrice(new BigDecimal("120"));
        audit.setQuantity(new BigDecimal("2"));
        audit.setFeeAmount(new BigDecimal("0.24"));
        when(pnlAuditor.auditAndRecord(anyLong(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(audit);

        engine.executeSell(7L, "SOL", 120.0, staleSnapshot, SignalContext.empty());
        engine.executeSell(7L, "SOL", 120.0, staleSnapshot, SignalContext.empty());

        verify(accountService, times(1)).increaseVirtualBalance(eq(7L), any());
        verify(pnlAuditor, times(1)).auditAndRecord(anyLong(), any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void rebuyOnReusedPositionRowResetsOpenTime() {
        User user = new User();
        user.setId(7L);
        user.setStatus(UserStatus.ACTIVE);
        user.setTradeMode(TradeMode.SIMULATION);
        when(userMapper.selectById(7L)).thenReturn(user);
        Position closedRow = openPosition(BigDecimal.ZERO);
        LocalDateTime firstEverOpen = closedRow.getCreatedTime();
        when(positionMapper.selectOne(any())).thenReturn(closedRow);
        when(strategyProfileService.inferDefaultProfile("SOL")).thenReturn(null);
        when(strategyProfileService.resolveOrInitProfile(anyLong(), any(), any())).thenReturn(new UserStrategy());
        when(accountService.getVirtualUsdtBalance(7L)).thenReturn(new BigDecimal("1000"));

        engine.executeBuy(7L, "SOL", 50.0);

        ArgumentCaptor<Position> captor = ArgumentCaptor.forClass(Position.class);
        verify(positionMapper).updateById(captor.capture());
        Position saved = captor.getValue();
        assertTrue(saved.getCreatedTime().isAfter(firstEverOpen), "复用持仓行时建仓时间必须重置为本轮建仓时间");
        assertEquals(0, saved.getQuantity().compareTo(new BigDecimal("20")));
    }
}
