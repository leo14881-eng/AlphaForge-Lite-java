package com.alphaforge.execution.controller;

import com.alphaforge.execution.dto.ApiResponse;
import com.alphaforge.execution.dto.StrategyProfileRequest;
import com.alphaforge.execution.entity.UserStrategy;
import com.alphaforge.execution.service.StrategyProfileService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 策略参数路由配置中心：供租户显式查询/设置某个资产的 CORE/MEME 画像标签与对应参数。
 */
@RestController
@RequestMapping("/api/v1/strategies")
@RequiredArgsConstructor
public class StrategyController {

    private final StrategyProfileService strategyProfileService;

    /**
     * 显式保存/更新某个"用户+资产"的策略画像路由；参数与画像标签不匹配时拒绝写入（拒绝混用）。
     */
    @PostMapping("/profile")
    public ApiResponse<UserStrategy> saveProfile(@Valid @RequestBody StrategyProfileRequest request) {
        UserStrategy saved = strategyProfileService.saveProfile(
                request.getUserId(), request.getAsset(), request.getAssetProfile(),
                request.getWeightA(), request.getWeightB(), request.getHysteresisWindow());
        return ApiResponse.success(saved);
    }

    /**
     * 查询某个"用户+资产"当前生效的策略画像路由；不存在则按内置白名单自动推断画像并建档。
     */
    @GetMapping("/{userId}/{asset}")
    public ApiResponse<UserStrategy> getProfile(@PathVariable Long userId, @PathVariable String asset) {
        UserStrategy strategy = strategyProfileService.resolveOrInitProfile(
                userId, asset, strategyProfileService.inferDefaultProfile(asset));
        return ApiResponse.success(strategy);
    }
}
