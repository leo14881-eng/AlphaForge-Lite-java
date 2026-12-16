package com.alphaforge.execution.service;

import com.alphaforge.execution.config.TwapProperties;
import com.alphaforge.execution.entity.OrderHistory;
import com.alphaforge.execution.entity.Position;
import com.alphaforge.execution.entity.UserApiKey;
import com.alphaforge.execution.enums.MarketState;
import com.alphaforge.execution.enums.TradeMode;
import com.alphaforge.execution.mapper.PositionMapper;
import com.alphaforge.execution.mapper.UserApiKeyMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TwapExecutionEngineTest {

    @BeforeAll
    static void initTableInfo() {
        TestTableInfo.init(UserApiKey.class);
    }

    @Test
    void failedSliceIsNotBookedAsFilledAndStaysInPosition() {
        PositionMapper positionMapper = mock(PositionMapper.class);
        UserApiKeyMapper apiKeyMapper = mock(UserApiKeyMapper.class);
        BinanceOrderGateway gateway = mock(BinanceOrderGateway.class);
        PnLAuditor pnlAuditor = mock(PnLAuditor.class);
        TwapProperties props = new TwapProperties();
        props.setMinSlices(3);
        props.setMaxSlices(3);
        props.setWindowMinMinutes(0);
        props.setWindowMaxMinutes(0);
        when(apiKeyMapper.selectOne(any())).thenReturn(new UserApiKey());
        when(pnlAuditor.auditAndRecord(anyLong(), anyString(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new OrderHistory());

        // 3 个切片：第 2 个下单失败，其余按 10 USDT 全部成交
        AtomicInteger calls = new AtomicInteger();
        when(gateway.placeMarketOrder(any(), anyString(), anyString(), any(), anyBoolean())).thenAnswer(inv -> {
            BigDecimal qty = inv.getArgument(3);
            if (calls.incrementAndGet() == 2) {
                throw new IllegalStateException("exchange rejected");
            }
            return new BinanceOrderGateway.OrderFillResult(1L, qty, qty.multiply(BigDecimal.TEN));
        });

        Position position = new Position();
        position.setId(1L);
        position.setUserId(7L);
        position.setAsset("SOL");
        position.setQuantity(new BigDecimal("3"));
        position.setAvgPrice(new BigDecimal("8"));
        position.setState(MarketState.RUNNING);
        position.setTradeMode(TradeMode.REAL_PLAY);
        position.setCreatedTime(LocalDateTime.now().minusDays(1));

        TwapExecutionEngine engine = new TwapExecutionEngine(positionMapper, apiKeyMapper, gateway, pnlAuditor, props,
                new TradeLockRegistry());
        engine.executeSellWithTwap(7L, "SOL", position, new BigDecimal("9"), SignalContext.empty());

        ArgumentCaptor<Position> saved = ArgumentCaptor.forClass(Position.class);
        verify(positionMapper, timeout(5000)).updateById(saved.capture());
        ArgumentCaptor<BigDecimal> auditedQty = ArgumentCaptor.forClass(BigDecimal.class);
        verify(pnlAuditor).auditAndRecord(anyLong(), anyString(), any(), any(), any(), eq(new BigDecimal("10.00000000")),
                auditedQty.capture(), eq(TradeMode.REAL_PLAY), any(), any());

        assertEquals(0, auditedQty.getValue().compareTo(new BigDecimal("2")), "只有真实成交的 2 个单位计入收益流水");
        assertEquals(0, saved.getValue().getQuantity().compareTo(BigDecimal.ONE), "失败切片的 1 个单位必须保留在持仓中");
        assertEquals(MarketState.RUNNING, saved.getValue().getState());
        engine.shutdown();
    }
}
