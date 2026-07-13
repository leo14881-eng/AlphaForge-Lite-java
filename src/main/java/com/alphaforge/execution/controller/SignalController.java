package com.alphaforge.execution.controller;

import com.alphaforge.execution.dto.ApiResponse;
import com.alphaforge.execution.dto.SignalRequest;
import com.alphaforge.execution.service.SignalDispatchService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

/**
 * 信号接收中心：接收 Python 策略大脑推送的全市场扫描信号，是策略端与 Java 执行服务之间唯一的接口边界。
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/signals")
@RequiredArgsConstructor
public class SignalController {

    private final SignalDispatchService signalDispatchService;

    /**
     * 接收策略信号并触发对应的交易执行动作。
     * DISCOVERY -> 自动买入建仓；EXIT -> 无条件最高优先级清仓；RUNNING -> 同步持仓状态；SLEEP -> 忽略。
     */
    @PostMapping("/trigger")
    public ApiResponse<Void> trigger(@Valid @RequestBody SignalRequest request) {
        if (request.getSignalTime() == null) {
            request.setSignalTime(LocalDateTime.now());
        }
        log.info("收到策略信号：asset={}, state={}, price={}, signalTime={}, targetUserId={}",
                request.getAsset(), request.getState(), request.getPrice(),
                request.getSignalTime(), request.getTargetUserId());

        signalDispatchService.dispatch(request);
        return ApiResponse.success();
    }
}
