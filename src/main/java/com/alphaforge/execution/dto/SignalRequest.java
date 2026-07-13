package com.alphaforge.execution.dto;

import com.alphaforge.execution.enums.MarketState;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 信号请求体：Python 策略大脑通过 /api/v1/signals/trigger 推送全市场扫描信号时使用。
 * Java 侧只做信号的忠实执行者，不参与策略判断。
 */
@Data
public class SignalRequest {

    /** 资产标的代码，如 SOL、DOGE 等，必填 */
    @NotBlank(message = "资产标的不能为空")
    private String asset;

    /** 本次触发的状态机状态：SLEEP/DISCOVERY/RUNNING/EXIT，必填 */
    @NotNull(message = "触发状态不能为空")
    private MarketState state;

    /** 信号产生时刻的实时市场价格（USDT计价），必填且必须为正数 */
    @NotNull(message = "当前价格不能为空")
    @DecimalMin(value = "0.0", inclusive = false, message = "价格必须大于0")
    private BigDecimal price;

    /** 信号产生时间，若 Python 端未传则由服务端接收时刻兜底填充 */
    private LocalDateTime signalTime;

    /**
     * 指定目标用户ID（可选）。
     * 为空时表示广播信号：由 {@link com.alphaforge.execution.service.SignalDispatchService}
     * 遍历所有关注该资产的活跃租户逐一执行；不为空时仅对指定用户执行，用于联调测试或精细化路由。
     */
    private Long targetUserId;

    /**
     * 资产过去24小时平均成交量（可选）。
     * EXIT信号触发实盘卖出时，驱动 TWAP 拆单引擎计算切片数量，缺失时 TWAP 退化为保守的最小切片数。
     */
    private BigDecimal averageVolume;

    /**
     * 触发本次信号时，Python 策略端多窗体投票共振机制中投票确认的窗体数（如3窗体中有2个确认），可选。
     * 与 {@link #votingWindowsTotal} 搭配，作为异常回撤时的风控熔断审计依据。
     */
    private Integer votingWindowsConfirmed;

    /** 触发本次信号时的窗体总数，可选 */
    private Integer votingWindowsTotal;
}
