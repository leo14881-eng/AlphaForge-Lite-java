package com.alphaforge.execution.service;

import com.alphaforge.execution.config.BinanceProperties;
import com.alphaforge.execution.entity.UserApiKey;
import com.alphaforge.execution.entity.UserVirtualAccount;
import com.alphaforge.execution.exception.BusinessException;
import com.alphaforge.execution.mapper.PositionMapper;
import com.alphaforge.execution.mapper.UserApiKeyMapper;
import com.alphaforge.execution.mapper.UserVirtualAccountMapper;
import com.alphaforge.execution.service.impl.BinanceAccountServiceImpl;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BinanceAccountServiceImplTest {

    @BeforeAll
    static void initTableInfo() {
        TestTableInfo.init(UserVirtualAccount.class, UserApiKey.class);
    }

    private static UserVirtualAccount account(String balance) {
        UserVirtualAccount a = new UserVirtualAccount();
        a.setUserId(7L);
        a.setUsdtBalance(new BigDecimal(balance));
        return a;
    }

    @Test
    void deductUsesConditionalAtomicUpdateInsteadOfReadModifyWrite() {
        UserVirtualAccountMapper mapper = mock(UserVirtualAccountMapper.class);
        when(mapper.selectOne(any())).thenReturn(account("100"));
        when(mapper.deductBalanceAtomically(7L, new BigDecimal("60"))).thenReturn(1);
        BinanceAccountServiceImpl service = new BinanceAccountServiceImpl(mapper, mock(PositionMapper.class),
                mock(UserApiKeyMapper.class), mock(CryptoService.class), new BinanceProperties());

        service.deductVirtualBalance(7L, new BigDecimal("60"));

        verify(mapper).deductBalanceAtomically(7L, new BigDecimal("60"));
        verify(mapper, never()).updateById(any(UserVirtualAccount.class));
    }

    @Test
    void deductFailsWhenConcurrentSpendLeftInsufficientBalance() {
        UserVirtualAccountMapper mapper = mock(UserVirtualAccountMapper.class);
        // 读到的快照看起来余额充足，但另一笔并发买入已经先扣走了，条件 UPDATE 影响 0 行
        when(mapper.selectOne(any())).thenReturn(account("100"));
        when(mapper.deductBalanceAtomically(anyLong(), any())).thenReturn(0);
        BinanceAccountServiceImpl service = new BinanceAccountServiceImpl(mapper, mock(PositionMapper.class),
                mock(UserApiKeyMapper.class), mock(CryptoService.class), new BinanceProperties());

        assertThrows(BusinessException.class, () -> service.deductVirtualBalance(7L, new BigDecimal("60")));
    }
}
