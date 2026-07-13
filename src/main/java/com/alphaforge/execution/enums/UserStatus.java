package com.alphaforge.execution.enums;

/**
 * 租户账户状态枚举，对应 users.status 字段。
 */
public enum UserStatus {

    /**
     * 正常：账户可正常登录、接收信号并触发下单。
     */
    ACTIVE,

    /**
     * 已禁用：账户被冻结（欠费/风控/用户主动注销等），信号分发中心应跳过该用户。
     */
    DISABLED
}
