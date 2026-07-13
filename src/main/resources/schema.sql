-- ============================================================================
-- AlphaForge-Lite 交易执行服务 —— 多租户 SaaS 数据库表结构
-- 方言：MySQL 8.0+（如需迁移至 PostgreSQL，仅需替换：
--   1) BIGINT AUTO_INCREMENT  ->  BIGSERIAL / GENERATED ALWAYS AS IDENTITY
--   2) DATETIME               ->  TIMESTAMP
--   3) ENGINE=InnoDB ... COMMENT='' 整行删除，注释改用 COMMENT ON）
-- ============================================================================

CREATE DATABASE IF NOT EXISTS `alphaforge_lite` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE `alphaforge_lite`;

-- ----------------------------------------------------------------------------
-- 1. 租户用户表
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `users` (
    `id`             BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '用户主键ID',
    `username`       VARCHAR(64)      NOT NULL COMMENT '登录用户名（租户唯一标识）',
    `password_hash`  VARCHAR(128)     NOT NULL COMMENT '密码哈希值（BCrypt等不可逆加密，禁止明文存储）',
    `status`         VARCHAR(16)      NOT NULL DEFAULT 'ACTIVE' COMMENT '账户状态：ACTIVE-正常 / DISABLED-已禁用',
    `trade_mode`     VARCHAR(16)      NOT NULL DEFAULT 'SIMULATION' COMMENT '该用户当前生效的交易模式：SIMULATION-模拟盘 / REAL_PLAY-实盘',
    `deleted`        TINYINT(1)       NOT NULL DEFAULT 0 COMMENT '逻辑删除标记：0-未删除 1-已删除',
    `created_time`   DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '账户创建时间',
    `updated_time`   DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='租户用户表';

-- ----------------------------------------------------------------------------
-- 2. 用户币安 API 密钥表（存储非对称加密后的密文）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `user_api_keys` (
    `id`                     BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id`                BIGINT UNSIGNED  NOT NULL COMMENT '所属用户ID，关联 users.id',
    `binance_api_key`        VARCHAR(256)     NOT NULL COMMENT '币安 API Key（公开标识，明文存储）',
    `binance_secret_key_enc` TEXT             NOT NULL COMMENT '币安 Secret Key 经 RSA 非对称加密后的 Base64 密文，服务端仅持有私钥可解密',
    `is_active`              TINYINT(1)       NOT NULL DEFAULT 1 COMMENT '是否为当前生效密钥：1-激活 0-停用',
    `created_time`           DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_time`           DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户币安API密钥表（加密存储）';

-- ----------------------------------------------------------------------------
-- 3. 实时持仓状态表（状态机核心表）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `positions` (
    `id`             BIGINT UNSIGNED   NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id`        BIGINT UNSIGNED   NOT NULL COMMENT '所属用户ID',
    `asset`          VARCHAR(32)       NOT NULL COMMENT '资产标的代码，如 SOL、DOGE 等（"币安人生"类高波动币种）',
    `avg_price`      DECIMAL(20,8)     NOT NULL DEFAULT 0 COMMENT '持仓均价（USDT计价）',
    `quantity`       DECIMAL(20,8)     NOT NULL DEFAULT 0 COMMENT '持仓数量',
    `state`          VARCHAR(16)       NOT NULL DEFAULT 'SLEEP' COMMENT '状态机当前状态：SLEEP/DISCOVERY/RUNNING/EXIT',
    `trade_mode`     VARCHAR(16)       NOT NULL DEFAULT 'SIMULATION' COMMENT '该持仓所属交易模式：SIMULATION-模拟盘 / REAL_PLAY-实盘',
    `created_time`   DATETIME          NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '首次建仓时间',
    `updated_time`   DATETIME          NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '状态最后更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_asset_mode` (`user_id`, `asset`, `trade_mode`),
    KEY `idx_state` (`state`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='实时持仓状态表';

-- ----------------------------------------------------------------------------
-- 4. 历史订单收益表（每一笔完整买卖闭环的审计流水）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `order_history` (
    `id`             BIGINT UNSIGNED   NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id`        BIGINT UNSIGNED   NOT NULL COMMENT '所属用户ID',
    `asset`          VARCHAR(32)       NOT NULL COMMENT '资产标的代码',
    `buy_time`       DATETIME          NOT NULL COMMENT '买入成交时间',
    `sell_time`      DATETIME          NOT NULL COMMENT '卖出成交时间',
    `buy_price`      DECIMAL(20,8)     NOT NULL COMMENT '买入成交均价',
    `sell_price`     DECIMAL(20,8)     NOT NULL COMMENT '卖出成交均价',
    `quantity`       DECIMAL(20,8)     NOT NULL COMMENT '本次交易数量',
    `trade_mode`     VARCHAR(16)       NOT NULL COMMENT '交易类型：SIMULATION-模拟 / REAL_PLAY-实盘',
    `fee_amount`     DECIMAL(20,8)     NOT NULL DEFAULT 0 COMMENT '摩擦交易手续费（USDT），按千分之一计提',
    `net_profit`     DECIMAL(20,8)     NOT NULL COMMENT '单笔订单净收益（USDT，已扣除手续费）',
    `profit_rate`    DECIMAL(10,4)     NOT NULL COMMENT '收益率（%）',
    `voting_windows_confirmed` INT     NULL COMMENT '触发本次卖出信号时，多窗体投票共振机制中投票确认的窗体数（如3窗体中有2个确认），Python策略端未提供时为NULL',
    `voting_windows_total`     INT     NULL COMMENT '触发本次卖出信号时的窗体总数，与voting_windows_confirmed搭配构成 voting_streak=confirmed/total 审计口径',
    `created_time`   DATETIME          NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '流水记录写入时间',
    PRIMARY KEY (`id`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_asset` (`asset`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='历史订单收益表';

-- ----------------------------------------------------------------------------
-- 5. 用户虚拟账户表（模拟盘 SIMULATION 模式下的虚拟资金池）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `user_virtual_account` (
    `id`               BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id`          BIGINT UNSIGNED  NOT NULL COMMENT '所属用户ID',
    `usdt_balance`     DECIMAL(20,8)    NOT NULL DEFAULT 10000 COMMENT '虚拟账户可用 USDT 余额，默认赠送 10000 模拟资金',
    `frozen_balance`   DECIMAL(20,8)    NOT NULL DEFAULT 0 COMMENT '冻结中的 USDT 余额（挂单占用，预留字段）',
    `updated_time`     DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户虚拟账户表（模拟盘资金池）';

-- ----------------------------------------------------------------------------
-- 6. 租户策略参数路由表（资产画像标签化动态参数路由，CORE主流币 vs MEME妖币）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `user_strategies` (
    `id`                 BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id`            BIGINT UNSIGNED  NOT NULL COMMENT '所属用户ID',
    `asset`              VARCHAR(32)      NOT NULL COMMENT '资产标的代码',
    `asset_profile`      VARCHAR(16)      NOT NULL COMMENT '资产画像标签：CORE-主流资产（敏感发现优先）/ MEME-高波动妖币（安全逃顶优先）',
    `weight_a`           DECIMAL(6,3)     NOT NULL COMMENT '敏感度权重（Lead Time导向），CORE推荐0.800，MEME推荐0.050',
    `weight_b`           DECIMAL(6,3)     NOT NULL COMMENT '抗洗盘权重（Crash Coverage导向），CORE推荐0.200，MEME推荐0.950',
    `hysteresis_window`  INT              NOT NULL COMMENT '迟滞确认窗口（tick数），CORE推荐2，MEME推荐4',
    `created_time`       DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_time`       DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_asset` (`user_id`, `asset`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='租户策略参数路由表（资产画像标签路由）';
