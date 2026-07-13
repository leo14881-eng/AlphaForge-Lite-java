package com.alphaforge.execution.controller;

import com.alphaforge.execution.dto.*;
import com.alphaforge.execution.entity.OrderHistory;
import com.alphaforge.execution.entity.Position;
import com.alphaforge.execution.entity.User;
import com.alphaforge.execution.exception.BusinessException;
import com.alphaforge.execution.mapper.OrderHistoryMapper;
import com.alphaforge.execution.mapper.PositionMapper;
import com.alphaforge.execution.mapper.UserMapper;
import com.alphaforge.execution.service.BinanceAccountService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 前端 API 适配层：为交易看板提供持仓列表、实时资产净值、历史订单明细以及每日行情代理接口。
 * 本 Controller 只做数据查询与 DTO 转换，不承载任何交易执行逻辑。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class MarketDataController {

    private final PositionMapper positionMapper;
    private final OrderHistoryMapper orderHistoryMapper;
    private final UserMapper userMapper;
    private final BinanceAccountService binanceAccountService;

    /**
     * 查询用户当前持仓列表（仅返回持仓数量大于0的记录）。
     */
    @GetMapping("/dashboard/{userId}/positions")
    public ApiResponse<List<PositionDTO>> listPositions(@PathVariable Long userId) {
        List<Position> positions = positionMapper.selectList(
                Wrappers.<Position>lambdaQuery()
                        .eq(Position::getUserId, userId)
                        .gt(Position::getQuantity, BigDecimal.ZERO)
        );
        List<PositionDTO> result = positions.stream().map(this::toPositionDTO).toList();
        return ApiResponse.success(result);
    }

    /**
     * 查询用户当前实时资产净值打点（USDT计价）。
     * 前端按固定频率轮询该接口即可拼接出完整的资产净值曲线数据流。
     */
    @GetMapping("/dashboard/{userId}/networth")
    public ApiResponse<NetWorthPointDTO> currentNetWorth(@PathVariable Long userId) {
        User user = requireUser(userId);
        BigDecimal totalAsset = binanceAccountService.getTotalAssetUsdt(userId, user.getTradeMode());
        return ApiResponse.success(new NetWorthPointDTO(LocalDateTime.now(), totalAsset));
    }

    /**
     * 分页查询用户历史订单单笔收益明细，按卖出时间倒序排列。
     */
    @GetMapping("/dashboard/{userId}/orders")
    public ApiResponse<Page<OrderHistoryDTO>> listOrderHistory(
            @PathVariable Long userId,
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize) {

        Page<OrderHistory> queryPage = new Page<>(pageNum, pageSize);
        Page<OrderHistory> resultPage = orderHistoryMapper.selectPage(queryPage,
                Wrappers.<OrderHistory>lambdaQuery()
                        .eq(OrderHistory::getUserId, userId)
                        .orderByDesc(OrderHistory::getSellTime)
        );

        Page<OrderHistoryDTO> dtoPage = new Page<>(resultPage.getCurrent(), resultPage.getSize(), resultPage.getTotal());
        dtoPage.setRecords(resultPage.getRecords().stream().map(this::toOrderHistoryDTO).toList());
        return ApiResponse.success(dtoPage);
    }

    /**
     * 每日行情数据代理接口（预留）。
     * 实盘联调阶段将对接币安现货 K 线接口 GET /api/v3/klines，当前版本先固化返回结构，占位返回空列表。
     */
    @GetMapping("/market/daily/{asset}")
    public ApiResponse<List<DailyMarketDTO>> dailyMarket(@PathVariable String asset) {
        return ApiResponse.success(List.of());
    }

    private User requireUser(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在：userId=" + userId);
        }
        return user;
    }

    private PositionDTO toPositionDTO(Position position) {
        PositionDTO dto = new PositionDTO();
        dto.setAsset(position.getAsset());
        dto.setAvgPrice(position.getAvgPrice());
        dto.setQuantity(position.getQuantity());
        dto.setState(position.getState());
        dto.setTradeMode(position.getTradeMode());
        dto.setUpdatedTime(position.getUpdatedTime());
        // 市值与浮动盈亏依赖实时行情价，前端结合行情推送流自行计算填充，此处留空
        return dto;
    }

    private OrderHistoryDTO toOrderHistoryDTO(OrderHistory order) {
        OrderHistoryDTO dto = new OrderHistoryDTO();
        dto.setId(order.getId());
        dto.setAsset(order.getAsset());
        dto.setBuyTime(order.getBuyTime());
        dto.setSellTime(order.getSellTime());
        dto.setBuyPrice(order.getBuyPrice());
        dto.setSellPrice(order.getSellPrice());
        dto.setQuantity(order.getQuantity());
        dto.setTradeMode(order.getTradeMode());
        dto.setFeeAmount(order.getFeeAmount());
        dto.setNetProfit(order.getNetProfit());
        dto.setProfitRate(order.getProfitRate());
        return dto;
    }
}
