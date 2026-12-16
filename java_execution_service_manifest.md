# AlphaForge-Lite Java 交易执行服务 —— 交付蓝图 (java_execution_service_manifest.md)

> 本文件由首席 Java 架构师固化生成，完整保存 v1.0 SaaS 雏形交易执行服务的全部源代码、数据库表结构与设计说明，供审查官与后续维护者存档核查。
> 本版本在 v1.0 主体基础上，追加了策略研发层（Python v0.9）移交的3条防御性架构红线：TWAP拆单、资产画像标签路由、多窗体投票共振审计。

- 技术栈：Java 17 + Spring Boot 3.2.5 + MyBatis-Plus 3.5.7（mybatis-spring显式升级至3.0.4，修复与Spring 6.1.4+的兼容性问题）+ MySQL 8 + Druid
- 架构分层：Controller -> Service -> Mapper（严格单向依赖）
- 并发模型：TradeLockRegistry（ConcurrentHashMap + ReentrantLock 细粒度锁，粒度：用户+资产维度）+ TWAP独立调度线程池
- 多租户隔离：所有业务表均以 user_id 作为强制过滤维度

---

## 目录结构
```
pom.xml
src/main/java/com/alphaforge/execution/ExecutionServiceApplication.java
src/main/java/com/alphaforge/execution/config/BinanceProperties.java
src/main/java/com/alphaforge/execution/config/CryptoProperties.java
src/main/java/com/alphaforge/execution/config/MetaObjectHandlerConfig.java
src/main/java/com/alphaforge/execution/config/MyBatisPlusConfig.java
src/main/java/com/alphaforge/execution/config/TradeProperties.java
src/main/java/com/alphaforge/execution/config/TwapProperties.java
src/main/java/com/alphaforge/execution/controller/MarketDataController.java
src/main/java/com/alphaforge/execution/controller/SignalController.java
src/main/java/com/alphaforge/execution/controller/StrategyController.java
src/main/java/com/alphaforge/execution/dto/ApiResponse.java
src/main/java/com/alphaforge/execution/dto/DailyMarketDTO.java
src/main/java/com/alphaforge/execution/dto/NetWorthPointDTO.java
src/main/java/com/alphaforge/execution/dto/OrderHistoryDTO.java
src/main/java/com/alphaforge/execution/dto/PositionDTO.java
src/main/java/com/alphaforge/execution/dto/SignalRequest.java
src/main/java/com/alphaforge/execution/dto/StrategyProfileRequest.java
src/main/java/com/alphaforge/execution/entity/OrderHistory.java
src/main/java/com/alphaforge/execution/entity/Position.java
src/main/java/com/alphaforge/execution/entity/User.java
src/main/java/com/alphaforge/execution/entity/UserApiKey.java
src/main/java/com/alphaforge/execution/entity/UserStrategy.java
src/main/java/com/alphaforge/execution/entity/UserVirtualAccount.java
src/main/java/com/alphaforge/execution/enums/AssetProfile.java
src/main/java/com/alphaforge/execution/enums/MarketState.java
src/main/java/com/alphaforge/execution/enums/TradeMode.java
src/main/java/com/alphaforge/execution/enums/UserStatus.java
src/main/java/com/alphaforge/execution/exception/BusinessException.java
src/main/java/com/alphaforge/execution/exception/GlobalExceptionHandler.java
src/main/java/com/alphaforge/execution/mapper/OrderHistoryMapper.java
src/main/java/com/alphaforge/execution/mapper/PositionMapper.java
src/main/java/com/alphaforge/execution/mapper/UserApiKeyMapper.java
src/main/java/com/alphaforge/execution/mapper/UserMapper.java
src/main/java/com/alphaforge/execution/mapper/UserStrategyMapper.java
src/main/java/com/alphaforge/execution/mapper/UserVirtualAccountMapper.java
src/main/java/com/alphaforge/execution/service/BinanceAccountService.java
src/main/java/com/alphaforge/execution/service/BinanceOrderGateway.java
src/main/java/com/alphaforge/execution/service/CryptoService.java
src/main/java/com/alphaforge/execution/service/OrderExecutionEngine.java
src/main/java/com/alphaforge/execution/service/PnLAuditor.java
src/main/java/com/alphaforge/execution/service/SignalContext.java
src/main/java/com/alphaforge/execution/service/SignalDispatchService.java
src/main/java/com/alphaforge/execution/service/StrategyProfileService.java
src/main/java/com/alphaforge/execution/service/TradeLockRegistry.java
src/main/java/com/alphaforge/execution/service/TwapExecutionEngine.java
src/main/java/com/alphaforge/execution/service/impl/BinanceAccountServiceImpl.java
src/main/java/com/alphaforge/execution/service/impl/BinanceOrderGatewayImpl.java
src/main/java/com/alphaforge/execution/service/impl/CryptoServiceImpl.java
src/main/java/com/alphaforge/execution/service/impl/PnLAuditorImpl.java
src/main/java/com/alphaforge/execution/service/impl/StrategyProfileServiceImpl.java
src/main/java/com/alphaforge/execution/util/BinanceSignatureUtil.java
src/main/resources/application.yml
src/main/resources/schema.sql
```

---

## 一、构建配置 —— pom.xml
```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.2.5</version>
        <relativePath/>
    </parent>

    <groupId>com.alphaforge</groupId>
    <artifactId>execution-service</artifactId>
    <version>1.0.0-SAAS</version>
    <name>AlphaForge-Lite-Execution-Service</name>
    <description>AlphaForge-Lite 交易执行服务 - 与 Python 策略大脑对接的工业级 Java 交易执行引擎（v1.0 SaaS 雏形）</description>

    <properties>
        <java.version>17</java.version>
        <mybatis-plus.version>3.5.7</mybatis-plus.version>
    </properties>

    <dependencies>
        <!-- Spring Web：提供 Controller / RestClient 能力 -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>

        <!-- 参数校验 -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-validation</artifactId>
        </dependency>

        <!-- MyBatis-Plus：ORM 增强框架，适配 Spring Boot 3 / Jakarta 命名空间 -->
        <dependency>
            <groupId>com.baomidou</groupId>
            <artifactId>mybatis-plus-boot-starter</artifactId>
            <version>${mybatis-plus.version}</version>
            <exclusions>
                <!-- mybatis-plus-boot-starter 3.5.7 传递依赖的 mybatis-spring 2.1.2 与 Spring Framework 6.1.4+
                     的 factoryBeanObjectType 属性类型不兼容（该属性类型由 String 变更为 Class），会导致启动期
                     IllegalArgumentException，此处显式排除并升级到修复该问题的 3.0.4 版本 -->
                <exclusion>
                    <groupId>org.mybatis</groupId>
                    <artifactId>mybatis-spring</artifactId>
                </exclusion>
            </exclusions>
        </dependency>
        <dependency>
            <groupId>org.mybatis</groupId>
            <artifactId>mybatis-spring</artifactId>
            <version>3.0.4</version>
        </dependency>

        <!-- MySQL 驱动 -->
        <dependency>
            <groupId>com.mysql</groupId>
            <artifactId>mysql-connector-j</artifactId>
            <scope>runtime</scope>
        </dependency>

        <!-- 连接池 -->
        <dependency>
            <groupId>com.alibaba</groupId>
            <artifactId>druid-spring-boot-3-starter</artifactId>
            <version>1.2.23</version>
        </dependency>

        <!-- Lombok：简化实体样板代码 -->
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <optional>true</optional>
        </dependency>

        <!-- 测试 -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>

    <build>
        <finalName>execution-service</finalName>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
                <configuration>
                    <excludes>
                        <exclude>
                            <groupId>org.projectlombok</groupId>
                            <artifactId>lombok</artifactId>
                        </exclude>
                    </excludes>
                </configuration>
            </plugin>
        </plugins>
    </build>
</project>
```

## 二、应用配置 —— src/main/resources/application.yml
```yaml
server:
  port: 8088
  servlet:
    context-path: /

spring:
  application:
    name: alphaforge-execution-service
  datasource:
    type: com.alibaba.druid.pool.DruidDataSource
    driver-class-name: com.mysql.cj.jdbc.Driver
    # 生产环境请通过环境变量注入，禁止将真实账号密码提交到仓库
    url: jdbc:mysql://127.0.0.1:3306/alphaforge_lite?useUnicode=true&characterEncoding=utf8&useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true
    username: ${DB_USERNAME:CHANGE_ME}
    password: ${DB_PASSWORD:CHANGE_ME}
    druid:
      initial-size: 5
      min-idle: 5
      max-active: 32
      test-while-idle: true
      validation-query: SELECT 1

mybatis-plus:
  mapper-locations: classpath*:mapper/**/*.xml
  configuration:
    map-underscore-to-camel-case: true
    log-impl: org.apache.ibatis.logging.stdout.StdOutImpl
  global-config:
    db-config:
      logic-delete-field: deleted
      logic-delete-value: 1
      logic-not-delete-value: 0
      id-type: auto

# AlphaForge 业务自定义配置
alphaforge:
  # RSA 非对称加密密钥对（用于加解密用户的币安 SecretKey）
  # 下方仅为占位示例值（非真实可用密钥），本地开发请通过环境变量 AF_RSA_PUBLIC_KEY / AF_RSA_PRIVATE_KEY 注入自行生成的密钥对，
  # 生产环境务必通过 KMS 下发，禁止将真实密钥提交到仓库
  crypto:
    rsa-public-key: ${AF_RSA_PUBLIC_KEY:CHANGE_ME_BASE64_X509_PUBLIC_KEY}
    rsa-private-key: ${AF_RSA_PRIVATE_KEY:CHANGE_ME_BASE64_PKCS8_PRIVATE_KEY}
  # 交易摩擦手续费率（千分之一）
  trade:
    fee-rate: 0.001
    # 单次建仓使用可用资金比例，默认全仓单标的进场
    buy-ratio: 1.0
  # 币安 REST API 基础地址（实盘模式使用，预留）
  binance:
    rest-base-url: https://api.binance.com
    recv-window: 5000
  # 实盘EXIT卖出的TWAP拆单防御（对冲策略研发层缺乏微观盘口深度的物理限制）
  twap:
    min-slices: 3
    max-slices: 10
    window-min-minutes: 5
    window-max-minutes: 15
    max-participation-ratio: 0.02
```

## 三、数据库表结构 —— src/main/resources/schema.sql
```sql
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
```

## 四、枚举定义 —— enums/

### `src/main/java/com/alphaforge/execution/enums/AssetProfile.java`
```java
package com.alphaforge.execution.enums;

/**
 * 资产画像标签枚举。
 * 回测证明一组策略参数无法通吃全场：主流资产需要敏感度优先，高波动妖币需要抗洗盘的迟滞性优先，
 * 二者的推荐参数互相冲突，必须按标签分别路由，详见 {@link com.alphaforge.execution.service.StrategyProfileService}。
 */
public enum AssetProfile {

    /**
     * 主流资产（如 BTC、ETH）：核心诉求是 Lead Time（敏感发现），采用高 Weight_A / 低 Weight_B / 短迟滞窗口。
     */
    CORE,

    /**
     * 高波动妖币（如 PEPE、DOGE）：核心诉求是 Crash Coverage（安全逃顶），采用低 Weight_A / 高 Weight_B / 长迟滞窗口。
     */
    MEME
}
```

### `src/main/java/com/alphaforge/execution/enums/MarketState.java`
```java
package com.alphaforge.execution.enums;

/**
 * 市场状态机状态枚举。
 * 与 Python 策略大脑的全市场扫描状态机严格对齐，Java 侧只做状态的接收与执行，不做状态推导。
 */
public enum MarketState {

    /**
     * 休眠：标的当前不满足任何策略条件，不持仓、不监控。
     */
    SLEEP,

    /**
     * 发现：标的触发建仓信号，策略端识别到潜在启动特征，执行引擎应立即尝试买入建仓。
     */
    DISCOVERY,

    /**
     * 运行：已完成建仓且标的处于正常拉升/持有阶段，持续持仓监控中。
     */
    RUNNING,

    /**
     * 离场：领导者砸盘或止盈止损条件触发，执行引擎应以最高优先级无条件清仓。
     */
    EXIT
}
```

### `src/main/java/com/alphaforge/execution/enums/TradeMode.java`
```java
package com.alphaforge.execution.enums;

/**
 * 交易模式枚举：决定订单执行引擎与资产对账服务在运行时选择哪一条执行链路。
 */
public enum TradeMode {

    /**
     * 模拟盘：不触碰真实资金，基于本地虚拟账户与实时行情价进行"虚拟撮合"，
     * 用于策略验证、新用户体验及回归测试。
     */
    SIMULATION,

    /**
     * 实盘：调用币安真实现货账户下单，产生真实资金变动，需严格校验用户 API 密钥与风控限制。
     */
    REAL_PLAY
}
```

### `src/main/java/com/alphaforge/execution/enums/UserStatus.java`
```java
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
```

## 五、实体层 —— entity/

### `src/main/java/com/alphaforge/execution/entity/OrderHistory.java`
```java
package com.alphaforge.execution.entity;

import com.alphaforge.execution.enums.TradeMode;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 历史订单收益实体，对应表 order_history。
 * 每一条记录代表一次完整的"买入->卖出"闭环交易，由 {@link com.alphaforge.execution.service.PnLAuditor}
 * 在清仓动作完成的瞬间生成并持久化，是收益审计与前端看板的唯一数据来源。
 */
@Data
@TableName("order_history")
public class OrderHistory {

    /** 主键ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属用户ID */
    private Long userId;

    /** 资产标的代码 */
    private String asset;

    /** 买入成交时间 */
    private LocalDateTime buyTime;

    /** 卖出成交时间 */
    private LocalDateTime sellTime;

    /** 买入成交均价 */
    private BigDecimal buyPrice;

    /** 卖出成交均价 */
    private BigDecimal sellPrice;

    /** 本次交易数量 */
    private BigDecimal quantity;

    /** 交易类型：SIMULATION-模拟 / REAL_PLAY-实盘 */
    private TradeMode tradeMode;

    /** 摩擦交易手续费（USDT），按千分之一计提 */
    private BigDecimal feeAmount;

    /** 单笔订单净收益（USDT，已扣除手续费） */
    private BigDecimal netProfit;

    /** 收益率（%） */
    private BigDecimal profitRate;

    /** 触发本次卖出信号时，多窗体投票共振机制中投票确认的窗体数；Python策略端未提供时为null */
    private Integer votingWindowsConfirmed;

    /** 触发本次卖出信号时的窗体总数，与votingWindowsConfirmed搭配构成 voting_streak=confirmed/total 审计口径 */
    private Integer votingWindowsTotal;

    /** 流水记录写入时间 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdTime;
}
```

### `src/main/java/com/alphaforge/execution/entity/Position.java`
```java
package com.alphaforge.execution.entity;

import com.alphaforge.execution.enums.MarketState;
import com.alphaforge.execution.enums.TradeMode;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 实时持仓状态实体，对应表 positions。
 * 这是状态机的核心落库对象：每个 (userId, asset, tradeMode) 三元组唯一对应一行持仓记录，
 * {@link com.alphaforge.execution.service.OrderExecutionEngine} 对该记录的读写必须持有并发锁。
 */
@Data
@TableName("positions")
public class Position {

    /** 主键ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属用户ID */
    private Long userId;

    /** 资产标的代码，如 SOL、DOGE 等 */
    private String asset;

    /** 持仓均价（USDT计价） */
    private BigDecimal avgPrice;

    /** 持仓数量 */
    private BigDecimal quantity;

    /** 状态机当前状态：SLEEP/DISCOVERY/RUNNING/EXIT */
    private MarketState state;

    /** 该持仓所属交易模式：SIMULATION-模拟盘 / REAL_PLAY-实盘 */
    private TradeMode tradeMode;

    /** 首次建仓时间 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdTime;

    /** 状态最后更新时间 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedTime;
}
```

### `src/main/java/com/alphaforge/execution/entity/User.java`
```java
package com.alphaforge.execution.entity;

import com.alphaforge.execution.enums.TradeMode;
import com.alphaforge.execution.enums.UserStatus;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 租户用户实体，对应表 users。
 * 每一个用户即为 SaaS 平台上的一个独立租户，拥有独立的持仓、订单流水与虚拟账户。
 */
@Data
@TableName("users")
public class User {

    /** 用户主键ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 登录用户名（租户唯一标识） */
    private String username;

    /** 密码哈希值（BCrypt等不可逆加密，禁止明文存储） */
    private String passwordHash;

    /** 账户状态：ACTIVE-正常 / DISABLED-已禁用 */
    private UserStatus status;

    /** 该用户当前生效的交易模式：SIMULATION-模拟盘 / REAL_PLAY-实盘 */
    private TradeMode tradeMode;

    /** 逻辑删除标记：0-未删除 1-已删除 */
    @TableLogic
    private Integer deleted;

    /** 账户创建时间 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdTime;

    /** 最后更新时间 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedTime;
}
```

### `src/main/java/com/alphaforge/execution/entity/UserApiKey.java`
```java
package com.alphaforge.execution.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户币安 API 密钥实体，对应表 user_api_keys。
 * SecretKey 在写入数据库前必须经过 {@link com.alphaforge.execution.service.CryptoService} 的 RSA 公钥加密，
 * 读取解密时使用服务端私钥，私钥永远不落库、不出进程边界。
 */
@Data
@TableName("user_api_keys")
public class UserApiKey {

    /** 主键ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属用户ID，关联 users.id */
    private Long userId;

    /** 币安 API Key（公开标识，明文存储） */
    private String binanceApiKey;

    /** 币安 Secret Key 经 RSA 非对称加密后的 Base64 密文 */
    private String binanceSecretKeyEnc;

    /** 是否为当前生效密钥：true-激活 false-停用 */
    private Boolean isActive;

    /** 创建时间 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdTime;

    /** 更新时间 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedTime;
}
```

### `src/main/java/com/alphaforge/execution/entity/UserStrategy.java`
```java
package com.alphaforge.execution.entity;

import com.alphaforge.execution.enums.AssetProfile;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 租户策略参数路由实体，对应表 user_strategies。
 * 记录每个租户在每个资产标的上生效的画像标签与对应参数，是资产标签化动态参数路由的唯一真源，
 * 由 {@link com.alphaforge.execution.service.StrategyProfileService} 统一管理，杜绝跨画像混用参数。
 */
@Data
@TableName("user_strategies")
public class UserStrategy {

    /** 主键ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属用户ID */
    private Long userId;

    /** 资产标的代码 */
    private String asset;

    /** 资产画像标签：CORE-主流资产 / MEME-高波动妖币 */
    private AssetProfile assetProfile;

    /** 敏感度权重（Lead Time 导向），CORE资产应取高值 */
    private BigDecimal weightA;

    /** 抗洗盘权重（Crash Coverage 导向），MEME资产应取高值 */
    private BigDecimal weightB;

    /** 迟滞确认窗口（tick数），画像不同推荐窗口不同，窗口越大越抗洗盘噪声但发现越迟钝 */
    private Integer hysteresisWindow;

    /** 创建时间 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdTime;

    /** 更新时间 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedTime;
}
```

### `src/main/java/com/alphaforge/execution/entity/UserVirtualAccount.java`
```java
package com.alphaforge.execution.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 用户虚拟账户实体，对应表 user_virtual_account。
 * 仅在 {@link com.alphaforge.execution.enums.TradeMode#SIMULATION} 模式下使用，
 * 作为本地"虚拟撮合"的资金池，不与任何真实资产发生关联。
 */
@Data
@TableName("user_virtual_account")
public class UserVirtualAccount {

    /** 主键ID */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属用户ID */
    private Long userId;

    /** 虚拟账户可用 USDT 余额 */
    private BigDecimal usdtBalance;

    /** 冻结中的 USDT 余额（挂单占用，预留字段） */
    private BigDecimal frozenBalance;

    /** 最后更新时间 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedTime;
}
```

## 六、Mapper 层 —— mapper/

### `src/main/java/com/alphaforge/execution/mapper/OrderHistoryMapper.java`
```java
package com.alphaforge.execution.mapper;

import com.alphaforge.execution.entity.OrderHistory;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 历史订单收益表 Mapper。
 */
@Mapper
public interface OrderHistoryMapper extends BaseMapper<OrderHistory> {
}
```

### `src/main/java/com/alphaforge/execution/mapper/PositionMapper.java`
```java
package com.alphaforge.execution.mapper;

import com.alphaforge.execution.entity.Position;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 持仓状态表 Mapper。
 */
@Mapper
public interface PositionMapper extends BaseMapper<Position> {
}
```

### `src/main/java/com/alphaforge/execution/mapper/UserApiKeyMapper.java`
```java
package com.alphaforge.execution.mapper;

import com.alphaforge.execution.entity.UserApiKey;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户API密钥表 Mapper。
 */
@Mapper
public interface UserApiKeyMapper extends BaseMapper<UserApiKey> {
}
```

### `src/main/java/com/alphaforge/execution/mapper/UserMapper.java`
```java
package com.alphaforge.execution.mapper;

import com.alphaforge.execution.entity.User;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户表 Mapper，继承 MyBatis-Plus BaseMapper 获得开箱即用的单表 CRUD 能力。
 */
@Mapper
public interface UserMapper extends BaseMapper<User> {
}
```

### `src/main/java/com/alphaforge/execution/mapper/UserStrategyMapper.java`
```java
package com.alphaforge.execution.mapper;

import com.alphaforge.execution.entity.UserStrategy;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 租户策略参数路由表 Mapper。
 */
@Mapper
public interface UserStrategyMapper extends BaseMapper<UserStrategy> {
}
```

### `src/main/java/com/alphaforge/execution/mapper/UserVirtualAccountMapper.java`
```java
package com.alphaforge.execution.mapper;

import com.alphaforge.execution.entity.UserVirtualAccount;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户虚拟账户表 Mapper。
 */
@Mapper
public interface UserVirtualAccountMapper extends BaseMapper<UserVirtualAccount> {
}
```

## 七、配置层 —— config/

### `src/main/java/com/alphaforge/execution/config/BinanceProperties.java`
```java
package com.alphaforge.execution.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 币安接口相关配置属性，对应 application.yml 中 alphaforge.binance 前缀配置项。
 * 仅供 {@link com.alphaforge.execution.enums.TradeMode#REAL_PLAY} 实盘链路使用。
 */
@Data
@Component
@ConfigurationProperties(prefix = "alphaforge.binance")
public class BinanceProperties {

    /** 币安 REST API 基础地址 */
    private String restBaseUrl = "https://api.binance.com";

    /** 请求有效时间窗口（毫秒），用于签名请求的 recvWindow 参数 */
    private long recvWindow = 5000L;
}
```

### `src/main/java/com/alphaforge/execution/config/CryptoProperties.java`
```java
package com.alphaforge.execution.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 加密相关配置属性，对应 application.yml 中 alphaforge.crypto 前缀配置项。
 * RSA 密钥对建议通过环境变量或 KMS 下发，禁止硬编码进代码仓库。
 */
@Data
@Component
@ConfigurationProperties(prefix = "alphaforge.crypto")
public class CryptoProperties {

    /** RSA 公钥（Base64编码，X.509格式），用于加密用户的币安 SecretKey */
    private String rsaPublicKey;

    /** RSA 私钥（Base64编码，PKCS8格式），仅服务端持有，用于解密 */
    private String rsaPrivateKey;
}
```

### `src/main/java/com/alphaforge/execution/config/MetaObjectHandlerConfig.java`
```java
package com.alphaforge.execution.config;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * MyBatis-Plus 自动填充处理器：统一处理 createdTime / updatedTime 字段，
 * 避免在每个 Service 中手动 set 时间戳，杜绝遗漏。
 */
@Component
public class MetaObjectHandlerConfig implements MetaObjectHandler {

    @Override
    public void insertFill(MetaObject metaObject) {
        LocalDateTime now = LocalDateTime.now();
        this.strictInsertFill(metaObject, "createdTime", LocalDateTime.class, now);
        this.strictInsertFill(metaObject, "updatedTime", LocalDateTime.class, now);
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        this.strictUpdateFill(metaObject, "updatedTime", LocalDateTime.class, LocalDateTime.now());
    }
}
```

### `src/main/java/com/alphaforge/execution/config/MyBatisPlusConfig.java`
```java
package com.alphaforge.execution.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 核心配置：注册分页拦截器插件。
 * 前端看板的历史订单明细、持仓列表等接口均依赖该插件实现物理分页，避免全表拉取。
 */
@Configuration
public class MyBatisPlusConfig {

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        return interceptor;
    }
}
```

### `src/main/java/com/alphaforge/execution/config/TradeProperties.java`
```java
package com.alphaforge.execution.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * 交易相关配置属性，对应 application.yml 中 alphaforge.trade 前缀配置项。
 */
@Data
@Component
@ConfigurationProperties(prefix = "alphaforge.trade")
public class TradeProperties {

    /** 摩擦交易手续费率，默认千分之一（0.001） */
    private BigDecimal feeRate = new BigDecimal("0.001");

    /**
     * 单次建仓使用可用资金的比例（0~1），默认 1.0 表示全仓单标的进场，
     * 与状态机"单标的 DISCOVERY -> RUNNING -> EXIT"的一次性进出场哲学保持一致。
     */
    private BigDecimal buyRatio = BigDecimal.ONE;
}
```

### `src/main/java/com/alphaforge/execution/config/TwapProperties.java`
```java
package com.alphaforge.execution.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * TWAP（时间加权平均）拆单配置。
 * 策略研发层（Python）仅基于日线级 OHLCV 数据做出判定，无法评估微观盘口的买卖单深度与突发踩踏风险；
 * 实盘卖出必须通过 TWAP 拆单对冲这一物理限制，相关参数见 {@link com.alphaforge.execution.service.TwapExecutionEngine}。
 */
@Data
@Component
@ConfigurationProperties(prefix = "alphaforge.twap")
public class TwapProperties {

    /** 最小切片数，即便持仓很小也至少拆成这么多笔，避免单笔金额过大冲击盘口 */
    private int minSlices = 3;

    /** 最大切片数，避免持仓过大时切片数量失控导致执行窗口拉得过长 */
    private int maxSlices = 10;

    /** 拆单执行窗口下限（分钟） */
    private int windowMinMinutes = 5;

    /** 拆单执行窗口上限（分钟） */
    private int windowMaxMinutes = 15;

    /** 单笔切片数量占资产24小时平均成交量的最大参与率，超过此比例则需要更多切片摊薄冲击 */
    private BigDecimal maxParticipationRatio = new BigDecimal("0.02");
}
```

## 八、DTO 层 —— dto/

### `src/main/java/com/alphaforge/execution/dto/ApiResponse.java`
```java
package com.alphaforge.execution.dto;

import lombok.Data;

/**
 * 统一 REST 响应包装体，所有 Controller 出口数据统一走该结构，便于前端做统一拦截处理。
 *
 * @param <T> 业务数据类型
 */
@Data
public class ApiResponse<T> {

    /** 状态码：0 表示成功，非 0 表示失败 */
    private int code;

    /** 提示信息 */
    private String message;

    /** 业务数据载荷 */
    private T data;

    public static <T> ApiResponse<T> success(T data) {
        ApiResponse<T> response = new ApiResponse<>();
        response.setCode(0);
        response.setMessage("success");
        response.setData(data);
        return response;
    }

    public static <T> ApiResponse<T> success() {
        return success(null);
    }

    public static <T> ApiResponse<T> fail(String message) {
        ApiResponse<T> response = new ApiResponse<>();
        response.setCode(-1);
        response.setMessage(message);
        return response;
    }

    public static <T> ApiResponse<T> fail(int code, String message) {
        ApiResponse<T> response = new ApiResponse<>();
        response.setCode(code);
        response.setMessage(message);
        return response;
    }
}
```

### `src/main/java/com/alphaforge/execution/dto/DailyMarketDTO.java`
```java
package com.alphaforge.execution.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 前端每日行情代理展示对象（预留）。
 * 由 {@link com.alphaforge.execution.controller.MarketDataController} 对接币安现货日K线接口后转换填充，
 * 当前版本先固化数据结构，实际数据拉取逻辑在实盘模块联调阶段接入。
 */
@Data
public class DailyMarketDTO {

    /** 资产标的代码 */
    private String asset;

    /** 交易日期 */
    private LocalDate tradeDate;

    /** 开盘价 */
    private BigDecimal openPrice;

    /** 最高价 */
    private BigDecimal highPrice;

    /** 最低价 */
    private BigDecimal lowPrice;

    /** 收盘价 */
    private BigDecimal closePrice;

    /** 成交量 */
    private BigDecimal volume;

    /** 涨跌幅（%） */
    private BigDecimal changeRate;
}
```

### `src/main/java/com/alphaforge/execution/dto/NetWorthPointDTO.java`
```java
package com.alphaforge.execution.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 前端看板 - 实时资产净值曲线数据点。
 * 由 {@link com.alphaforge.execution.service.BinanceAccountService#getTotalAssetUsdt} 在每次调用时
 * 打点生成，前端按时间序列渲染净值走势折线图。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class NetWorthPointDTO {

    /** 打点时刻 */
    private LocalDateTime time;

    /** 当前总资产净值（USDT） */
    private BigDecimal totalAssetUsdt;
}
```

### `src/main/java/com/alphaforge/execution/dto/OrderHistoryDTO.java`
```java
package com.alphaforge.execution.dto;

import com.alphaforge.execution.enums.TradeMode;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 前端看板 - 历史订单单笔收益明细展示对象。
 */
@Data
public class OrderHistoryDTO {

    /** 订单流水ID */
    private Long id;

    /** 资产标的代码 */
    private String asset;

    /** 买入成交时间 */
    private LocalDateTime buyTime;

    /** 卖出成交时间 */
    private LocalDateTime sellTime;

    /** 买入成交均价 */
    private BigDecimal buyPrice;

    /** 卖出成交均价 */
    private BigDecimal sellPrice;

    /** 交易数量 */
    private BigDecimal quantity;

    /** 交易类型：SIMULATION-模拟 / REAL_PLAY-实盘 */
    private TradeMode tradeMode;

    /** 手续费（USDT） */
    private BigDecimal feeAmount;

    /** 单笔订单净收益（USDT） */
    private BigDecimal netProfit;

    /** 收益率（%） */
    private BigDecimal profitRate;
}
```

### `src/main/java/com/alphaforge/execution/dto/PositionDTO.java`
```java
package com.alphaforge.execution.dto;

import com.alphaforge.execution.enums.MarketState;
import com.alphaforge.execution.enums.TradeMode;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 前端看板 - 用户当前持仓展示对象。
 */
@Data
public class PositionDTO {

    /** 资产标的代码 */
    private String asset;

    /** 持仓均价 */
    private BigDecimal avgPrice;

    /** 持仓数量 */
    private BigDecimal quantity;

    /** 持仓市值（quantity * 最新价，由调用方结合实时行情计算后填充，可为空） */
    private BigDecimal marketValue;

    /** 浮动盈亏（USDT，可为空，需结合实时行情计算） */
    private BigDecimal unrealizedPnl;

    /** 状态机当前状态 */
    private MarketState state;

    /** 交易模式 */
    private TradeMode tradeMode;

    /** 持仓最后更新时间 */
    private LocalDateTime updatedTime;
}
```

### `src/main/java/com/alphaforge/execution/dto/SignalRequest.java`
```java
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
```

### `src/main/java/com/alphaforge/execution/dto/StrategyProfileRequest.java`
```java
package com.alphaforge.execution.dto;

import com.alphaforge.execution.enums.AssetProfile;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 资产画像路由配置请求体：供租户显式设置某个资产的 CORE/MEME 画像与参数（可选，缺省走推荐预设）。
 */
@Data
public class StrategyProfileRequest {

    /** 用户ID，必填 */
    @NotNull(message = "用户ID不能为空")
    private Long userId;

    /** 资产标的代码，必填 */
    @NotBlank(message = "资产标的不能为空")
    private String asset;

    /** 资产画像标签：CORE / MEME，必填 */
    @NotNull(message = "资产画像标签不能为空")
    private AssetProfile assetProfile;

    /** 敏感度权重，缺省使用画像推荐预设 */
    private BigDecimal weightA;

    /** 抗洗盘权重，缺省使用画像推荐预设 */
    private BigDecimal weightB;

    /** 迟滞确认窗口，缺省使用画像推荐预设 */
    private Integer hysteresisWindow;
}
```

## 九、Service 层 —— service/

### `src/main/java/com/alphaforge/execution/service/BinanceAccountService.java`
```java
package com.alphaforge.execution.service;

import com.alphaforge.execution.enums.TradeMode;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 币安账户对账服务接口：根据交易模式动态切换资产获取链路。
 * SIMULATION 模式读取本地虚拟账户表；REAL_PLAY 模式对接币安真实钱包接口。
 */
public interface BinanceAccountService {

    /**
     * 获取用户当前总资产净值（USDT计价），使用持仓均价估算持仓市值。
     *
     * @param userId 用户ID
     * @param mode   交易模式，决定走虚拟账户还是真实钱包
     * @return 总资产净值（USDT）
     */
    BigDecimal getTotalAssetUsdt(Long userId, TradeMode mode);

    /**
     * 获取用户当前总资产净值（USDT计价），使用调用方传入的实时行情价精确计算持仓市值，
     * 用于前端净值曲线打点等对精度要求较高的场景。
     *
     * @param userId         用户ID
     * @param mode           交易模式
     * @param latestPriceMap 资产代码 -> 最新价格 的映射，缺失的资产退化为持仓均价估算
     * @return 总资产净值（USDT）
     */
    BigDecimal getTotalAssetUsdt(Long userId, TradeMode mode, Map<String, BigDecimal> latestPriceMap);

    /**
     * 获取用户虚拟账户可用 USDT 余额（仅 SIMULATION 模式使用）。
     *
     * @param userId 用户ID
     * @return 虚拟账户可用余额
     */
    BigDecimal getVirtualUsdtBalance(Long userId);

    /**
     * 扣减用户虚拟账户 USDT 余额（买入时调用），要求调用方已持有该用户的并发锁。
     *
     * @param userId 用户ID
     * @param amount 扣减金额（必须为正数）
     */
    void deductVirtualBalance(Long userId, BigDecimal amount);

    /**
     * 增加用户虚拟账户 USDT 余额（卖出回款时调用），要求调用方已持有该用户的并发锁。
     *
     * @param userId 用户ID
     * @param amount 增加金额（必须为正数）
     */
    void increaseVirtualBalance(Long userId, BigDecimal amount);

    /**
     * 查询币安真实现货钱包 USDT 余额（仅 REAL_PLAY 模式使用，预留网络请求实现）。
     *
     * @param userId 用户ID
     * @return 真实钱包 USDT 余额（free + locked）
     */
    BigDecimal getRealWalletUsdtBalance(Long userId);
}
```

### `src/main/java/com/alphaforge/execution/service/BinanceOrderGateway.java`
```java
package com.alphaforge.execution.service;

import com.alphaforge.execution.entity.UserApiKey;

import java.math.BigDecimal;

/**
 * 币安现货下单网关接口：统一封装真实市价单的签名、请求发送与响应解析，
 * 是 {@link OrderExecutionEngine}（建仓）与 {@link TwapExecutionEngine}（TWAP拆单卖出）
 * 共用的唯一网络下单出口，避免下单逻辑在多处重复实现。
 */
public interface BinanceOrderGateway {

    /**
     * 提交一笔市价单（预留：实盘联调阶段接入真实币安网络环境后即可直接生效）。
     *
     * @param apiKey          用户API密钥
     * @param symbol          交易对，如 SOLUSDT
     * @param side            BUY / SELL
     * @param amount          买入时为花费的 USDT 金额（quoteOrderQty），卖出时为标的数量（quantity）
     * @param isQuoteOrderQty true 表示 amount 为 quoteOrderQty，false 表示 amount 为 quantity
     * @return 订单成交结果（成交数量、成交均价）
     */
    OrderFillResult placeMarketOrder(UserApiKey apiKey, String symbol, String side,
                                      BigDecimal amount, boolean isQuoteOrderQty);

    /**
     * 订单成交结果。
     *
     * @param orderId            币安订单ID
     * @param executedQty        实际成交数量
     * @param cummulativeQuoteQty 实际成交金额（USDT）
     */
    record OrderFillResult(Long orderId, BigDecimal executedQty, BigDecimal cummulativeQuoteQty) {

        /**
         * 计算本次成交均价；成交数量为0时返回传入的兜底价，避免除零异常。
         */
        public BigDecimal avgPrice(BigDecimal fallbackPrice) {
            if (executedQty == null || executedQty.compareTo(BigDecimal.ZERO) <= 0) {
                return fallbackPrice;
            }
            return cummulativeQuoteQty.divide(executedQty, 8, java.math.RoundingMode.HALF_UP);
        }
    }
}
```

### `src/main/java/com/alphaforge/execution/service/CryptoService.java`
```java
package com.alphaforge.execution.service;

/**
 * 非对称加解密服务接口：负责用户币安 SecretKey 在落库前后的加解密。
 * 加密使用 RSA 公钥（可下发给任意可信调用方），解密使用 RSA 私钥（仅服务端持有，永不出进程边界）。
 */
public interface CryptoService {

    /**
     * 使用 RSA 公钥加密明文，返回 Base64 编码的密文，可直接落库。
     *
     * @param plainText 明文（如币安 SecretKey）
     * @return Base64 编码的密文
     */
    String encrypt(String plainText);

    /**
     * 使用 RSA 私钥解密 Base64 编码的密文，返回明文。
     *
     * @param cipherTextBase64 Base64 编码的密文
     * @return 解密后的明文
     */
    String decrypt(String cipherTextBase64);
}
```

### `src/main/java/com/alphaforge/execution/service/OrderExecutionEngine.java`
```java
package com.alphaforge.execution.service;

import com.alphaforge.execution.config.TradeProperties;
import com.alphaforge.execution.entity.Position;
import com.alphaforge.execution.entity.User;
import com.alphaforge.execution.entity.UserApiKey;
import com.alphaforge.execution.entity.UserStrategy;
import com.alphaforge.execution.enums.MarketState;
import com.alphaforge.execution.enums.TradeMode;
import com.alphaforge.execution.enums.UserStatus;
import com.alphaforge.execution.exception.BusinessException;
import com.alphaforge.execution.mapper.PositionMapper;
import com.alphaforge.execution.mapper.UserApiKeyMapper;
import com.alphaforge.execution.mapper.UserMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 模拟/实盘双模交易执行引擎。
 * 这是整个执行服务的并发核心：所有针对"用户+资产"维度的持仓与资产变更操作，
 * 都必须先获取 {@link TradeLockRegistry} 提供的细粒度锁，避免同一标的的
 * 并发信号（如 DISCOVERY 与 EXIT 几乎同时到达）造成持仓状态错乱或资金重复扣减。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderExecutionEngine {

    static final int AMOUNT_SCALE = 8;
    private static final String QUOTE_ASSET = "USDT";

    private final PositionMapper positionMapper;
    private final UserMapper userMapper;
    private final UserApiKeyMapper userApiKeyMapper;
    private final BinanceAccountService binanceAccountService;
    private final BinanceOrderGateway binanceOrderGateway;
    private final PnLAuditor pnlAuditor;
    private final TradeProperties tradeProperties;
    private final TradeLockRegistry tradeLockRegistry;
    private final TwapExecutionEngine twapExecutionEngine;
    private final StrategyProfileService strategyProfileService;

    /**
     * 执行买入建仓。收到 DISCOVERY 信号时由信号分发中心调用。
     *
     * @param userId       用户ID
     * @param asset        资产标的代码
     * @param currentPrice 当前实时市场价（来自 Python 策略端推送）
     */
    public void executeBuy(Long userId, String asset, double currentPrice) {
        ReentrantLock lock = tradeLockRegistry.resolveLock(userId, asset);
        lock.lock();
        try {
            User user = userMapper.selectById(userId);
            if (user == null) {
                throw new BusinessException("用户不存在：userId=" + userId);
            }
            if (user.getStatus() != UserStatus.ACTIVE) {
                log.warn("用户账户非激活状态，跳过买入：userId={}, status={}", userId, user.getStatus());
                return;
            }

            TradeMode mode = user.getTradeMode();
            BigDecimal price = BigDecimal.valueOf(currentPrice);

            Position existing = findPosition(userId, asset, mode);
            if (existing != null && existing.getQuantity().compareTo(BigDecimal.ZERO) > 0) {
                log.warn("用户已持有该标的仓位，跳过重复买入：userId={}, asset={}, quantity={}",
                        userId, asset, existing.getQuantity());
                return;
            }

            // 资产画像标签路由：建仓前必须解析/初始化该"用户+资产"的CORE/MEME参数画像，
            // 不同画像对应互斥的敏感度/抗洗盘参数，此处只做路由解析与审计记录，不参与本引擎的下单决策
            UserStrategy strategy = strategyProfileService.resolveOrInitProfile(
                    userId, asset, strategyProfileService.inferDefaultProfile(asset));
            log.info("建仓已挂载资产画像：userId={}, asset={}, profile={}, weightA={}, weightB={}, hysteresisWindow={}",
                    userId, asset, strategy.getAssetProfile(), strategy.getWeightA(), strategy.getWeightB(),
                    strategy.getHysteresisWindow());

            if (mode == TradeMode.SIMULATION) {
                buySimulation(userId, asset, price, existing);
            } else {
                buyRealPlay(userId, asset, price, existing);
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * 执行卖出清仓（不携带信号上下文的兼容重载，TWAP拆单退化为默认最小切片数，投票共振数据记为N/A）。
     * 收到 EXIT 信号时由信号分发中心以最高优先级无条件调用。
     *
     * @param userId       用户ID
     * @param asset        资产标的代码
     * @param currentPrice 当前实时市场价
     * @param position     待清仓的持仓记录（由调用方查库传入，避免引擎内部重复查询）
     */
    public void executeSell(Long userId, String asset, double currentPrice, Position position) {
        executeSell(userId, asset, currentPrice, position, SignalContext.empty());
    }

    /**
     * 执行卖出清仓（增强重载，携带信号上下文：24小时平均成交量驱动TWAP精确定切片数，
     * 投票共振窗体数用于PnLAuditor的强制审计记录）。
     *
     * @param userId       用户ID
     * @param asset        资产标的代码
     * @param currentPrice 当前实时市场价
     * @param position     待清仓的持仓记录
     * @param context      信号上下文（可用 {@link SignalContext#empty()} 兜底）
     */
    public void executeSell(Long userId, String asset, double currentPrice, Position position, SignalContext context) {
        ReentrantLock lock = tradeLockRegistry.resolveLock(userId, asset);
        lock.lock();
        try {
            if (position == null || position.getQuantity().compareTo(BigDecimal.ZERO) <= 0) {
                log.warn("用户当前无可平仓位，跳过卖出：userId={}, asset={}", userId, asset);
                return;
            }

            TradeMode mode = position.getTradeMode();
            BigDecimal price = BigDecimal.valueOf(currentPrice);

            if (mode == TradeMode.REAL_PLAY) {
                // 实盘链路严禁一把梭市价单：委托给 TwapExecutionEngine 异步拆单执行，
                // 该方法立即返回，不阻塞信号处理线程；清仓收尾（含释放本锁）由 TWAP 引擎在全部切片成交后完成。
                twapExecutionEngine.executeSellWithTwap(userId, asset, position, price, context);
                return;
            }

            // SIMULATION：本地虚拟撮合，单笔即时全额成交
            sellSimulationAndFinalize(userId, asset, position, price, context);
        } finally {
            lock.unlock();
        }
    }

    /**
     * 模拟盘卖出并完成收益审计与持仓清零（同步、即时成交）。
     */
    private void sellSimulationAndFinalize(Long userId, String asset, Position position, BigDecimal price,
                                            SignalContext context) {
        BigDecimal sellQuantity = position.getQuantity();
        BigDecimal buyPrice = position.getAvgPrice();
        LocalDateTime buyTime = position.getCreatedTime();
        LocalDateTime sellTime = LocalDateTime.now();

        var auditResult = pnlAuditor.auditAndRecord(userId, asset, buyTime, sellTime,
                buyPrice, price, sellQuantity, TradeMode.SIMULATION,
                context.votingWindowsConfirmed(), context.votingWindowsTotal());

        // 按"卖出金额 - 手续费"净额回补虚拟账户余额
        BigDecimal netCredit = auditResult.getSellPrice().multiply(auditResult.getQuantity())
                .subtract(auditResult.getFeeAmount())
                .setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);
        binanceAccountService.increaseVirtualBalance(userId, netCredit);

        clearPosition(position);
        log.info("模拟盘清仓完成：userId={}, asset={}, quantity={}, netProfit={} USDT",
                userId, asset, sellQuantity, auditResult.getNetProfit());
    }

    /**
     * 清空持仓，状态回归 SLEEP，等待下一次 DISCOVERY 信号。
     */
    void clearPosition(Position position) {
        position.setQuantity(BigDecimal.ZERO);
        position.setAvgPrice(BigDecimal.ZERO);
        position.setState(MarketState.SLEEP);
        positionMapper.updateById(position);
    }

    Position findPosition(Long userId, String asset, TradeMode mode) {
        return positionMapper.selectOne(
                Wrappers.<Position>lambdaQuery()
                        .eq(Position::getUserId, userId)
                        .eq(Position::getAsset, asset)
                        .eq(Position::getTradeMode, mode)
        );
    }

    // ------------------------------------------------------------------
    // SIMULATION 模拟盘链路：本地虚拟撮合，不发起任何真实网络下单请求
    // ------------------------------------------------------------------

    private void buySimulation(Long userId, String asset, BigDecimal price, Position existing) {
        BigDecimal balance = binanceAccountService.getVirtualUsdtBalance(userId);
        BigDecimal buyAmount = balance.multiply(tradeProperties.getBuyRatio()).setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);
        if (buyAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("虚拟账户可用余额不足，无法建仓：userId=" + userId + ", balance=" + balance);
        }

        BigDecimal quantity = buyAmount.divide(price, AMOUNT_SCALE, RoundingMode.HALF_UP);

        // 虚拟撮合：直接扣除虚拟账户 USDT
        binanceAccountService.deductVirtualBalance(userId, buyAmount);

        upsertPosition(userId, asset, TradeMode.SIMULATION, price, quantity, existing);
        log.info("模拟盘建仓完成：userId={}, asset={}, price={}, quantity={}, 花费={} USDT",
                userId, asset, price, quantity, buyAmount);
    }

    // ------------------------------------------------------------------
    // REAL_PLAY 实盘链路：通过 BinanceOrderGateway 预留币安现货 REST 下单接口
    // ------------------------------------------------------------------

    private void buyRealPlay(Long userId, String asset, BigDecimal price, Position existing) {
        UserApiKey apiKey = requireActiveApiKey(userId);
        BigDecimal walletBalance = binanceAccountService.getRealWalletUsdtBalance(userId);
        BigDecimal buyAmount = walletBalance.multiply(tradeProperties.getBuyRatio()).setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);
        if (buyAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("实盘钱包可用余额不足，无法建仓：userId=" + userId + ", balance=" + walletBalance);
        }

        // 买入不涉及市场冲击对抗需求（做多方向的建仓在策略研发端已有独立的敏感度控制），
        // 以 quoteOrderQty（花费的 USDT 金额）方式一次性市价买入，避免精度换算误差
        BinanceOrderGateway.OrderFillResult response =
                binanceOrderGateway.placeMarketOrder(apiKey, asset + QUOTE_ASSET, "BUY", buyAmount, true);

        BigDecimal avgPrice = response.avgPrice(price);
        upsertPosition(userId, asset, TradeMode.REAL_PLAY, avgPrice, response.executedQty(), existing);
        log.info("实盘建仓订单已提交：userId={}, asset={}, orderId={}, avgPrice={}, executedQty={}",
                userId, asset, response.orderId(), avgPrice, response.executedQty());
    }

    private UserApiKey requireActiveApiKey(Long userId) {
        UserApiKey apiKey = userApiKeyMapper.selectOne(
                Wrappers.<UserApiKey>lambdaQuery()
                        .eq(UserApiKey::getUserId, userId)
                        .eq(UserApiKey::getIsActive, true)
                        .last("LIMIT 1")
        );
        if (apiKey == null) {
            throw new BusinessException("用户尚未配置有效的币安实盘API密钥：userId=" + userId);
        }
        return apiKey;
    }

    /**
     * 新建或复用持仓行：由于 positions 表对 (user_id, asset, trade_mode) 建立了唯一约束，
     * 同一用户同一标的的历次建仓复用同一行记录，而非每次都插入新行。
     */
    private void upsertPosition(Long userId, String asset, TradeMode mode, BigDecimal avgPrice,
                                 BigDecimal quantity, Position existing) {
        if (existing != null) {
            existing.setAvgPrice(avgPrice.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP));
            existing.setQuantity(quantity.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP));
            existing.setState(MarketState.RUNNING);
            positionMapper.updateById(existing);
            return;
        }
        Position position = new Position();
        position.setUserId(userId);
        position.setAsset(asset);
        position.setAvgPrice(avgPrice.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP));
        position.setQuantity(quantity.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP));
        position.setState(MarketState.RUNNING);
        position.setTradeMode(mode);
        positionMapper.insert(position);
    }
}
```

### `src/main/java/com/alphaforge/execution/service/PnLAuditor.java`
```java
package com.alphaforge.execution.service;

import com.alphaforge.execution.entity.OrderHistory;
import com.alphaforge.execution.enums.TradeMode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 收益审计计算器：在清仓动作执行完毕的瞬间被调用，负责计提摩擦手续费、
 * 精确计算单笔订单的绝对净收益与收益率，并将完整流水持久化写入 order_history 表。
 * 全平台唯一的"钱怎么算"逻辑收口点，{@link OrderExecutionEngine} 不得自行重复计算收益。
 */
public interface PnLAuditor {

    /**
     * 审计并记录一笔完整的买入->卖出闭环交易。
     *
     * @param userId                  用户ID
     * @param asset                   资产标的代码
     * @param buyTime                 买入成交时间
     * @param sellTime                卖出成交时间
     * @param buyPrice                买入成交均价
     * @param sellPrice               卖出成交均价
     * @param quantity                交易数量
     * @param tradeMode               交易模式：模拟 / 实盘
     * @param votingWindowsConfirmed  触发本次卖出信号时，多窗体投票共振机制中投票确认的窗体数，可为null
     * @param votingWindowsTotal      触发本次卖出信号时的窗体总数，可为null
     * @return 已持久化的订单流水实体（含计算出的手续费、净收益、收益率），
     *         调用方可据此获取 {@code sellAmount - feeAmount} 作为实际到账金额
     */
    OrderHistory auditAndRecord(Long userId, String asset, LocalDateTime buyTime, LocalDateTime sellTime,
                                 BigDecimal buyPrice, BigDecimal sellPrice, BigDecimal quantity, TradeMode tradeMode,
                                 Integer votingWindowsConfirmed, Integer votingWindowsTotal);
}
```

### `src/main/java/com/alphaforge/execution/service/SignalContext.java`
```java
package com.alphaforge.execution.service;

import java.math.BigDecimal;

/**
 * 信号上下文：承载 Python 策略端随信号一并推送的辅助决策数据，
 * 在 {@link OrderExecutionEngine}、{@link TwapExecutionEngine}、{@link PnLAuditor} 之间透传，
 * 避免为每一个新增的信号附加字段都新增一个方法重载。
 *
 * @param averageVolume24h        资产过去24小时平均成交量，驱动TWAP拆单切片数计算；缺失为null时TWAP退化为保守最小切片数
 * @param votingWindowsConfirmed  触发本次信号时，多窗体投票共振机制中投票确认的窗体数；缺失为null
 * @param votingWindowsTotal      触发本次信号时的窗体总数；缺失为null
 */
public record SignalContext(BigDecimal averageVolume24h, Integer votingWindowsConfirmed, Integer votingWindowsTotal) {

    private static final SignalContext EMPTY = new SignalContext(null, null, null);

    /**
     * 无任何辅助数据的空上下文，用于兼容不携带这些字段的旧调用方。
     */
    public static SignalContext empty() {
        return EMPTY;
    }

    /**
     * 格式化投票共振窗体数为 "confirmed/total" 形式，任一字段缺失时返回 "N/A"，供日志强制打印。
     */
    public String votingStreakLabel() {
        if (votingWindowsConfirmed == null || votingWindowsTotal == null) {
            return "N/A";
        }
        return votingWindowsConfirmed + "/" + votingWindowsTotal;
    }
}
```

### `src/main/java/com/alphaforge/execution/service/SignalDispatchService.java`
```java
package com.alphaforge.execution.service;

import com.alphaforge.execution.dto.SignalRequest;
import com.alphaforge.execution.entity.Position;
import com.alphaforge.execution.entity.User;
import com.alphaforge.execution.enums.MarketState;
import com.alphaforge.execution.enums.UserStatus;
import com.alphaforge.execution.mapper.PositionMapper;
import com.alphaforge.execution.mapper.UserMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/**
 * 信号分发中心：接收全市场扫描信号后，将其广播给所有符合条件的租户，
 * 并逐一路由到 {@link OrderExecutionEngine} 执行实际的买入/卖出动作。
 * Python 策略端只感知"全市场"，不感知具体租户，租户级别的路由与容错完全由本服务承担。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SignalDispatchService {

    private final UserMapper userMapper;
    private final PositionMapper positionMapper;
    private final OrderExecutionEngine orderExecutionEngine;

    /**
     * 分发一条信号。
     *
     * @param signal 信号请求体
     */
    public void dispatch(SignalRequest signal) {
        String asset = signal.getAsset();
        double price = signal.getPrice().doubleValue();
        List<Long> targetUserIds = resolveTargetUserIds(signal.getTargetUserId());
        SignalContext context = new SignalContext(
                signal.getAverageVolume(), signal.getVotingWindowsConfirmed(), signal.getVotingWindowsTotal());

        if (targetUserIds.isEmpty()) {
            log.warn("信号分发中心未找到任何符合条件的活跃租户，本次信号被忽略：asset={}, state={}", asset, signal.getState());
            return;
        }

        switch (signal.getState()) {
            case DISCOVERY -> targetUserIds.forEach(userId ->
                    safeExecute(userId, asset, () -> orderExecutionEngine.executeBuy(userId, asset, price)));
            case EXIT -> targetUserIds.forEach(userId ->
                    safeExecute(userId, asset, () -> forceSell(userId, asset, price, context)));
            case RUNNING -> targetUserIds.forEach(userId ->
                    safeExecute(userId, asset, () -> syncRunningState(userId, asset)));
            case SLEEP -> log.debug("收到 SLEEP 状态信号，无需执行任何持仓动作：asset={}", asset);
        }
    }

    /**
     * EXIT 信号：无条件启动最高优先级自动卖出，只要该用户在该标的上仍有持仓即执行，
     * 不受当前 state 字段限制（哪怕状态机因异常未及时流转到 RUNNING，也必须清仓）。
     */
    private void forceSell(Long userId, String asset, double price, SignalContext context) {
        Position position = findOpenPosition(userId, asset);
        if (position == null) {
            log.debug("EXIT信号：用户当前无持仓，无需卖出：userId={}, asset={}", userId, asset);
            return;
        }
        orderExecutionEngine.executeSell(userId, asset, price, position, context);
    }

    /**
     * RUNNING 信号：标的已进入正常运行阶段，若用户存在对应持仓则同步状态机状态展示，不触发资金变更。
     */
    private void syncRunningState(Long userId, String asset) {
        Position position = findOpenPosition(userId, asset);
        if (position == null) {
            return;
        }
        if (position.getState() != MarketState.RUNNING) {
            position.setState(MarketState.RUNNING);
            positionMapper.updateById(position);
        }
    }

    /**
     * 查询用户在指定标的下当前持有数量大于0的持仓行（无论模拟盘还是实盘）。
     */
    private Position findOpenPosition(Long userId, String asset) {
        return positionMapper.selectOne(
                Wrappers.<Position>lambdaQuery()
                        .eq(Position::getUserId, userId)
                        .eq(Position::getAsset, asset)
                        .gt(Position::getQuantity, BigDecimal.ZERO)
                        .last("LIMIT 1")
        );
    }

    /**
     * 解析本次信号的目标租户列表：指定了 targetUserId 则只路由给该用户，
     * 否则广播给平台所有 ACTIVE 状态的租户。
     */
    private List<Long> resolveTargetUserIds(Long targetUserId) {
        if (targetUserId != null) {
            return List.of(targetUserId);
        }
        return userMapper.selectList(
                Wrappers.<User>lambdaQuery().eq(User::getStatus, UserStatus.ACTIVE)
        ).stream().map(User::getId).toList();
    }

    /**
     * 单租户执行异常隔离：一个用户的下单失败（如余额不足、API密钥失效）不应影响
     * 同一批次内其他用户的正常执行，异常仅记录日志，不向上抛出。
     */
    private void safeExecute(Long userId, String asset, Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            log.error("信号执行失败，已隔离本次异常，不影响其他租户：userId={}, asset={}, error={}",
                    userId, asset, e.getMessage(), e);
        }
    }
}
```

### `src/main/java/com/alphaforge/execution/service/StrategyProfileService.java`
```java
package com.alphaforge.execution.service;

import com.alphaforge.execution.entity.UserStrategy;
import com.alphaforge.execution.enums.AssetProfile;

import java.math.BigDecimal;

/**
 * 资产画像标签路由服务：主流资产（CORE）需要高敏感度、高波动妖币（MEME）需要抗洗盘迟滞性，
 * 二者推荐参数互相冲突，本服务负责按标签初始化推荐参数、校验参数边界，杜绝跨画像混用。
 */
public interface StrategyProfileService {

    /**
     * 解析或初始化某个"用户+资产"的策略路由记录：已存在则直接返回，不存在则按 inferredProfile
     * 的推荐预设自动建档。供交易执行引擎在建仓前被动调用，不做强校验（不阻断交易流程）。
     *
     * @param userId          用户ID
     * @param asset           资产标的代码
     * @param inferredProfile 推断出的画像标签（未建档时用于初始化）
     * @return 当前生效的策略路由记录
     */
    UserStrategy resolveOrInitProfile(Long userId, String asset, AssetProfile inferredProfile);

    /**
     * 显式保存/更新某个"用户+资产"的策略路由参数（供策略配置API调用），
     * 保存前强制执行边界校验，参数与画像标签不匹配时拒绝写入（拒绝混用）。
     *
     * @param userId           用户ID
     * @param asset            资产标的代码
     * @param profile          资产画像标签
     * @param weightA          敏感度权重，为null时使用画像推荐预设
     * @param weightB          抗洗盘权重，为null时使用画像推荐预设
     * @param hysteresisWindow 迟滞确认窗口，为null时使用画像推荐预设
     * @return 保存后的策略路由记录
     */
    UserStrategy saveProfile(Long userId, String asset, AssetProfile profile,
                              BigDecimal weightA, BigDecimal weightB, Integer hysteresisWindow);

    /**
     * 按资产代码推断默认画像标签：内置主流资产白名单（BTC、ETH等）判定为 CORE，其余一律判定为 MEME。
     *
     * @param asset 资产标的代码
     * @return 推断出的画像标签
     */
    AssetProfile inferDefaultProfile(String asset);
}
```

### `src/main/java/com/alphaforge/execution/service/TradeLockRegistry.java`
```java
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
```

### `src/main/java/com/alphaforge/execution/service/TwapExecutionEngine.java`
```java
package com.alphaforge.execution.service;

import com.alphaforge.execution.config.TwapProperties;
import com.alphaforge.execution.entity.Position;
import com.alphaforge.execution.entity.UserApiKey;
import com.alphaforge.execution.enums.MarketState;
import com.alphaforge.execution.enums.TradeMode;
import com.alphaforge.execution.exception.BusinessException;
import com.alphaforge.execution.mapper.PositionMapper;
import com.alphaforge.execution.mapper.UserApiKeyMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/**
 * TWAP（时间加权平均）拆单执行引擎。
 *
 * 策略研发层（Python）仅基于日线级 OHLCV 数据做出判定，无法评估微观盘口的买卖单深度与突发踩踏风险；
 * 因此执行端收到日线级卖出信号（EXIT）后，严禁在 REAL_PLAY 模式下直接挂单一笔大额市价单或单一限价单，
 * 必须按资产过去24小时平均成交量将订单切碎为 N 个子订单，在 5-15 分钟的滚动窗口内分批滑入市场，
 * 在执行层对冲研发层缺乏微观流动性数据的物理限制。
 *
 * SIMULATION 模式不存在真实市场冲击问题，不走本引擎，由 {@link OrderExecutionEngine} 同步即时虚拟成交。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TwapExecutionEngine {

    private static final int AMOUNT_SCALE = OrderExecutionEngine.AMOUNT_SCALE;
    private static final String QUOTE_ASSET = "USDT";

    /** 收尾看门狗相对执行窗口的宽限时间：超过"窗口时长+此宽限"仍未收尾，判定为异常卡死并强制自愈 */
    private static final long WATCHDOG_GRACE_MILLIS = 2 * 60_000L;

    private final PositionMapper positionMapper;
    private final UserApiKeyMapper userApiKeyMapper;
    private final BinanceOrderGateway binanceOrderGateway;
    private final PnLAuditor pnlAuditor;
    private final TwapProperties twapProperties;
    private final TradeLockRegistry tradeLockRegistry;

    /**
     * 拆单调度线程池：守护线程，不阻塞应用关闭；固定4个线程即可覆盖同一时刻多个租户/标的并行拆单的场景。
     */
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "twap-sell-scheduler");
        thread.setDaemon(true);
        return thread;
    });

    /**
     * "用户+资产"维度的 TWAP 在途标记：防止同一持仓的清仓任务尚未结束时，
     * 重复的 EXIT 信号再次发起一轮新的拆单（会导致超卖）。
     */
    private final ConcurrentHashMap<String, Boolean> inFlight = new ConcurrentHashMap<>();

    @PreDestroy
    public void shutdown() {
        scheduler.shutdown();
    }

    /**
     * 发起一次 TWAP 拆单清仓（异步，立即返回，不阻塞调用方线程）。
     *
     * @param userId         用户ID
     * @param asset          资产标的代码
     * @param position       待清仓的持仓记录（调用方需已确认 quantity > 0）
     * @param referencePrice 触发清仓时的参考市场价，作为子订单执行失败时的兜底计价
     * @param context        信号上下文（携带24小时平均成交量与投票共振窗体数）
     */
    public void executeSellWithTwap(Long userId, String asset, Position position,
                                     BigDecimal referencePrice, SignalContext context) {
        String key = userId + ":" + asset;
        if (inFlight.putIfAbsent(key, Boolean.TRUE) != null) {
            log.warn("TWAP清仓任务正在进行中，忽略本次重复EXIT信号：userId={}, asset={}", userId, asset);
            return;
        }

        UserApiKey apiKey;
        try {
            apiKey = requireActiveApiKey(userId);
        } catch (RuntimeException e) {
            inFlight.remove(key);
            throw e;
        }

        BigDecimal totalQuantity = position.getQuantity();
        int sliceCount = computeSliceCount(totalQuantity, context.averageVolume24h());
        long windowMillis = computeWindowMillis(sliceCount);
        long intervalMillis = sliceCount <= 1 ? 0 : windowMillis / sliceCount;

        log.warn("研发层日线级信号缺乏微观盘口深度，EXIT卖出严禁一把梭市价单：启动TWAP拆单，"
                        + "userId={}, asset={}, totalQuantity={}, sliceCount={}, windowMillis={}, voting_streak={}",
                userId, asset, totalQuantity, sliceCount, windowMillis, context.votingStreakLabel());

        List<Fill> fills = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger remaining = new AtomicInteger(sliceCount);
        BigDecimal sliceQty = totalQuantity.divide(BigDecimal.valueOf(sliceCount), AMOUNT_SCALE, RoundingMode.DOWN);

        for (int i = 0; i < sliceCount; i++) {
            boolean isLast = i == sliceCount - 1;
            BigDecimal qty = isLast
                    ? totalQuantity.subtract(sliceQty.multiply(BigDecimal.valueOf(sliceCount - 1)))
                    : sliceQty;
            long delay = (long) i * intervalMillis;
            scheduler.schedule(
                    () -> executeSlice(userId, asset, apiKey, qty, referencePrice, fills, remaining, position, key, context),
                    delay, TimeUnit.MILLISECONDS);
        }

        // 收尾看门狗：正常情况下最后一个切片成交会触发 finalizeTwapSell 并清除 inFlight 标记；
        // 若因异常（子订单方法抛出未捕获错误、调度线程池被拒绝执行等）导致 remaining 永远减不到0，
        // 在"预期窗口时长 + 宽限期"后强制自愈，避免该用户该资产的仓位永久卡死、再也接收不了EXIT信号。
        scheduler.schedule(() -> watchdogSelfHeal(userId, asset, key, remaining),
                windowMillis + WATCHDOG_GRACE_MILLIS, TimeUnit.MILLISECONDS);
    }

    /**
     * 执行单个 TWAP 子订单；全部子订单完成后触发一次性收尾（持仓清零 + 收益审计）。
     */
    private void executeSlice(Long userId, String asset, UserApiKey apiKey, BigDecimal qty, BigDecimal referencePrice,
                               List<Fill> fills, AtomicInteger remaining, Position position, String inFlightKey,
                               SignalContext context) {
        try {
            BinanceOrderGateway.OrderFillResult result =
                    binanceOrderGateway.placeMarketOrder(apiKey, asset + QUOTE_ASSET, "SELL", qty, false);
            fills.add(new Fill(result.executedQty(), result.avgPrice(referencePrice)));
        } catch (Exception e) {
            log.error("TWAP子订单执行失败，按信号参考价兜底记账：userId={}, asset={}, qty={}", userId, asset, qty, e);
            fills.add(new Fill(qty, referencePrice));
        } finally {
            if (remaining.decrementAndGet() == 0) {
                finalizeTwapSell(userId, asset, position, fills, referencePrice, inFlightKey, context);
            }
        }
    }

    /**
     * 全部切片成交完毕后的收尾：计算成交量加权平均价（VWAP），完成收益审计并清空持仓。
     */
    private void finalizeTwapSell(Long userId, String asset, Position position, List<Fill> fills,
                                   BigDecimal referencePrice, String inFlightKey, SignalContext context) {
        ReentrantLock lock = tradeLockRegistry.resolveLock(userId, asset);
        lock.lock();
        try {
            // 看门狗可能已经先一步自愈过（inFlight被提前清除），此处若发现标记已不存在，说明本次收尾已判定为异常，
            // 为避免和看门狗的自愈路径重复处理同一笔持仓，直接跳过正常收尾逻辑
            if (!inFlight.containsKey(inFlightKey)) {
                log.warn("TWAP收尾时发现看门狗已先行自愈本次清仓任务，跳过重复收尾：userId={}, asset={}", userId, asset);
                return;
            }

            BigDecimal totalQty = fills.stream().map(Fill::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal totalAmount = fills.stream()
                    .map(f -> f.quantity().multiply(f.price()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal vwap = totalQty.compareTo(BigDecimal.ZERO) > 0
                    ? totalAmount.divide(totalQty, AMOUNT_SCALE, RoundingMode.HALF_UP)
                    : referencePrice;

            var auditResult = pnlAuditor.auditAndRecord(userId, asset, position.getCreatedTime(), LocalDateTime.now(),
                    position.getAvgPrice(), vwap, totalQty, TradeMode.REAL_PLAY,
                    context.votingWindowsConfirmed(), context.votingWindowsTotal());

            position.setQuantity(BigDecimal.ZERO);
            position.setAvgPrice(BigDecimal.ZERO);
            position.setState(MarketState.SLEEP);
            positionMapper.updateById(position);

            log.info("TWAP拆单清仓完成：userId={}, asset={}, 切片数={}, VWAP={}, netProfit={} USDT, voting_streak={}",
                    userId, asset, fills.size(), vwap, auditResult.getNetProfit(), context.votingStreakLabel());
        } finally {
            lock.unlock();
            inFlight.remove(inFlightKey);
        }
    }

    /**
     * 收尾看门狗：修复"锁真空期"内若收尾回调因异常从未触发，inFlight 标记会永久卡住该仓位的缺陷。
     * 到期发现任务仍在途（remaining未归零）时，只强制清除 inFlight 标记以恢复该仓位对新EXIT信号的响应能力，
     * 不代为猜测部分成交结果、不擅自清空持仓或写入收益流水——留给运维人工核对真实成交情况后处理，
     * 避免自愈逻辑本身引入错误的资金记账。
     */
    private void watchdogSelfHeal(Long userId, String asset, String inFlightKey, AtomicInteger remaining) {
        if (remaining.get() > 0 && inFlight.remove(inFlightKey) != null) {
            log.error("TWAP拆单清仓超时未收尾（可能存在子订单异常挂起），看门狗强制自愈并解除仓位锁死，"
                            + "但未清空持仓/未写入收益流水，请人工核对真实成交情况：userId={}, asset={}, 剩余未完成切片={}",
                    userId, asset, remaining.get());
        }
    }

    /**
     * 计算拆单切片数：目标是让单笔切片数量不超过24小时平均成交量的 {@link TwapProperties#getMaxParticipationRatio()}，
     * 并约束在 [minSlices, maxSlices] 区间内；均量缺失时保守取最小切片数。
     */
    private int computeSliceCount(BigDecimal totalQuantity, BigDecimal averageVolume24h) {
        if (averageVolume24h == null || averageVolume24h.compareTo(BigDecimal.ZERO) <= 0) {
            return twapProperties.getMinSlices();
        }
        BigDecimal maxPerSlice = averageVolume24h.multiply(twapProperties.getMaxParticipationRatio());
        if (maxPerSlice.compareTo(BigDecimal.ZERO) <= 0) {
            return twapProperties.getMinSlices();
        }
        int estimated = totalQuantity.divide(maxPerSlice, 0, RoundingMode.UP).intValue();
        return Math.min(Math.max(estimated, twapProperties.getMinSlices()), twapProperties.getMaxSlices());
    }

    /**
     * 根据切片数在 [windowMinMinutes, windowMaxMinutes] 区间内线性插值出本次拆单的执行窗口时长。
     */
    private long computeWindowMillis(int sliceCount) {
        int span = twapProperties.getMaxSlices() - twapProperties.getMinSlices();
        double ratio = span <= 0 ? 0 : (double) (sliceCount - twapProperties.getMinSlices()) / span;
        long windowMinutes = twapProperties.getWindowMinMinutes()
                + Math.round(ratio * (twapProperties.getWindowMaxMinutes() - twapProperties.getWindowMinMinutes()));
        return windowMinutes * 60_000L;
    }

    private UserApiKey requireActiveApiKey(Long userId) {
        UserApiKey apiKey = userApiKeyMapper.selectOne(
                Wrappers.<UserApiKey>lambdaQuery()
                        .eq(UserApiKey::getUserId, userId)
                        .eq(UserApiKey::getIsActive, true)
                        .last("LIMIT 1")
        );
        if (apiKey == null) {
            throw new BusinessException("用户尚未配置有效的币安实盘API密钥：userId=" + userId);
        }
        return apiKey;
    }

    /**
     * 单个子订单的成交结果（数量、成交价）。
     */
    private record Fill(BigDecimal quantity, BigDecimal price) {
    }
}
```

## 十、Service 实现层 —— service/impl/

### `src/main/java/com/alphaforge/execution/service/impl/BinanceAccountServiceImpl.java`
```java
package com.alphaforge.execution.service.impl;

import com.alphaforge.execution.config.BinanceProperties;
import com.alphaforge.execution.entity.Position;
import com.alphaforge.execution.entity.UserApiKey;
import com.alphaforge.execution.entity.UserVirtualAccount;
import com.alphaforge.execution.enums.TradeMode;
import com.alphaforge.execution.exception.BusinessException;
import com.alphaforge.execution.mapper.PositionMapper;
import com.alphaforge.execution.mapper.UserApiKeyMapper;
import com.alphaforge.execution.mapper.UserVirtualAccountMapper;
import com.alphaforge.execution.service.BinanceAccountService;
import com.alphaforge.execution.service.CryptoService;
import com.alphaforge.execution.util.BinanceSignatureUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

/**
 * 币安账户对账服务实现。
 * SIMULATION 链路：完全基于本地数据库（user_virtual_account + positions）计算，不发起任何网络请求。
 * REAL_PLAY 链路：对接币安现货账户 REST 接口（预留），使用用户加密存储的 API 密钥进行 HMAC-SHA256 签名请求。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BinanceAccountServiceImpl implements BinanceAccountService {

    private final UserVirtualAccountMapper userVirtualAccountMapper;
    private final PositionMapper positionMapper;
    private final UserApiKeyMapper userApiKeyMapper;
    private final CryptoService cryptoService;
    private final BinanceProperties binanceProperties;

    private final RestClient restClient = RestClient.create();

    @Override
    public BigDecimal getTotalAssetUsdt(Long userId, TradeMode mode) {
        return getTotalAssetUsdt(userId, mode, Map.of());
    }

    @Override
    public BigDecimal getTotalAssetUsdt(Long userId, TradeMode mode, Map<String, BigDecimal> latestPriceMap) {
        if (mode == TradeMode.REAL_PLAY) {
            // 实盘模式：真实钱包余额本身已包含全部资产折算，直接返回币安接口计算结果
            return getRealWalletUsdtBalance(userId);
        }

        // 模拟盘模式：总资产 = 虚拟账户可用余额 + 持仓市值（优先使用实时行情价，缺失时退化为持仓均价）
        BigDecimal balance = getVirtualUsdtBalance(userId);
        List<Position> positions = positionMapper.selectList(
                Wrappers.<Position>lambdaQuery()
                        .eq(Position::getUserId, userId)
                        .eq(Position::getTradeMode, TradeMode.SIMULATION)
                        .gt(Position::getQuantity, BigDecimal.ZERO)
        );

        BigDecimal positionMarketValue = BigDecimal.ZERO;
        for (Position position : positions) {
            BigDecimal price = latestPriceMap.getOrDefault(position.getAsset(), position.getAvgPrice());
            positionMarketValue = positionMarketValue.add(position.getQuantity().multiply(price));
        }
        return balance.add(positionMarketValue).setScale(8, RoundingMode.HALF_UP);
    }

    @Override
    public BigDecimal getVirtualUsdtBalance(Long userId) {
        UserVirtualAccount account = getOrInitVirtualAccount(userId);
        return account.getUsdtBalance();
    }

    @Override
    public void deductVirtualBalance(Long userId, BigDecimal amount) {
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("扣减金额必须大于0");
        }
        UserVirtualAccount account = getOrInitVirtualAccount(userId);
        if (account.getUsdtBalance().compareTo(amount) < 0) {
            throw new BusinessException("虚拟账户余额不足，当前余额：" + account.getUsdtBalance() + "，需扣减：" + amount);
        }
        account.setUsdtBalance(account.getUsdtBalance().subtract(amount));
        userVirtualAccountMapper.updateById(account);
    }

    @Override
    public void increaseVirtualBalance(Long userId, BigDecimal amount) {
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("增加金额必须大于0");
        }
        UserVirtualAccount account = getOrInitVirtualAccount(userId);
        account.setUsdtBalance(account.getUsdtBalance().add(amount));
        userVirtualAccountMapper.updateById(account);
    }

    @Override
    public BigDecimal getRealWalletUsdtBalance(Long userId) {
        UserApiKey apiKey = userApiKeyMapper.selectOne(
                Wrappers.<UserApiKey>lambdaQuery()
                        .eq(UserApiKey::getUserId, userId)
                        .eq(UserApiKey::getIsActive, true)
                        .last("LIMIT 1")
        );
        if (apiKey == null) {
            throw new BusinessException("用户尚未配置有效的币安实盘API密钥，无法查询真实钱包资产");
        }

        String secretKey = cryptoService.decrypt(apiKey.getBinanceSecretKeyEnc());
        long timestamp = System.currentTimeMillis();
        String queryString = "timestamp=" + timestamp + "&recvWindow=" + binanceProperties.getRecvWindow();
        String signature = BinanceSignatureUtil.sign(queryString, secretKey);

        // 预留：币安现货账户信息接口 GET /api/v3/account，实盘联调阶段接入真实网络环境后即可直接生效
        BinanceAccountResponse response = restClient.get()
                .uri(binanceProperties.getRestBaseUrl() + "/api/v3/account?" + queryString + "&signature=" + signature)
                .header("X-MBX-APIKEY", apiKey.getBinanceApiKey())
                .retrieve()
                .body(BinanceAccountResponse.class);

        if (response == null || response.balances() == null) {
            throw new BusinessException("查询币安真实钱包资产失败：接口无响应");
        }

        return response.balances().stream()
                .filter(b -> "USDT".equalsIgnoreCase(b.asset()))
                .map(b -> b.free().add(b.locked()))
                .findFirst()
                .orElse(BigDecimal.ZERO);
    }

    /**
     * 获取或初始化用户虚拟账户；首次访问时自动开户并赠送初始模拟资金，避免新用户空账户报错。
     */
    private UserVirtualAccount getOrInitVirtualAccount(Long userId) {
        UserVirtualAccount account = userVirtualAccountMapper.selectOne(
                Wrappers.<UserVirtualAccount>lambdaQuery().eq(UserVirtualAccount::getUserId, userId)
        );
        if (account != null) {
            return account;
        }
        UserVirtualAccount fresh = new UserVirtualAccount();
        fresh.setUserId(userId);
        fresh.setUsdtBalance(new BigDecimal("10000"));
        fresh.setFrozenBalance(BigDecimal.ZERO);
        userVirtualAccountMapper.insert(fresh);
        return fresh;
    }

    /**
     * 币安 /api/v3/account 响应体的最小化映射（预留，仅解析本服务需要的字段）。
     */
    private record BinanceAccountResponse(List<BinanceBalance> balances) {
    }

    private record BinanceBalance(String asset, BigDecimal free, BigDecimal locked) {
    }
}
```

### `src/main/java/com/alphaforge/execution/service/impl/BinanceOrderGatewayImpl.java`
```java
package com.alphaforge.execution.service.impl;

import com.alphaforge.execution.config.BinanceProperties;
import com.alphaforge.execution.entity.UserApiKey;
import com.alphaforge.execution.service.BinanceOrderGateway;
import com.alphaforge.execution.service.CryptoService;
import com.alphaforge.execution.util.BinanceSignatureUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;

/**
 * 币安现货下单网关实现。
 * 预留：POST /api/v3/order 市价单接口，实盘联调阶段接入真实网络环境后即可直接生效。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BinanceOrderGatewayImpl implements BinanceOrderGateway {

    private final CryptoService cryptoService;
    private final BinanceProperties binanceProperties;

    private final RestClient restClient = RestClient.create();

    @Override
    public OrderFillResult placeMarketOrder(UserApiKey apiKey, String symbol, String side,
                                             BigDecimal amount, boolean isQuoteOrderQty) {
        String secretKey = cryptoService.decrypt(apiKey.getBinanceSecretKeyEnc());
        long timestamp = System.currentTimeMillis();

        String amountParam = isQuoteOrderQty ? "quoteOrderQty=" + amount : "quantity=" + amount;
        String queryString = "symbol=" + symbol + "&side=" + side + "&type=MARKET&" + amountParam
                + "&timestamp=" + timestamp + "&recvWindow=" + binanceProperties.getRecvWindow();
        String signature = BinanceSignatureUtil.sign(queryString, secretKey);

        OrderFillResult result = restClient.post()
                .uri(binanceProperties.getRestBaseUrl() + "/api/v3/order?" + queryString + "&signature=" + signature)
                .header("X-MBX-APIKEY", apiKey.getBinanceApiKey())
                .retrieve()
                .body(OrderFillResult.class);

        log.info("币安市价单已提交：symbol={}, side={}, {}={}, orderId={}",
                symbol, side, isQuoteOrderQty ? "quoteOrderQty" : "quantity", amount,
                result == null ? null : result.orderId());
        return result;
    }
}
```

### `src/main/java/com/alphaforge/execution/service/impl/CryptoServiceImpl.java`
```java
package com.alphaforge.execution.service.impl;

import com.alphaforge.execution.config.CryptoProperties;
import com.alphaforge.execution.exception.BusinessException;
import com.alphaforge.execution.service.CryptoService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * RSA 非对称加解密服务实现。
 * 密钥对来自 {@link CryptoProperties}（应用启动时由环境变量 / KMS 注入），
 * 采用 RSA/ECB/OAEPWithSHA-256AndMGF1Padding 填充方案，安全强度满足 SecretKey 这类短明文的加密需求。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CryptoServiceImpl implements CryptoService {

    private static final String ALGORITHM = "RSA";
    private static final String TRANSFORMATION = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding";

    private final CryptoProperties cryptoProperties;

    /** 解析后的公钥对象，启动时预加载，避免每次加解密重复解析 Base64 与 KeyFactory 开销 */
    private volatile PublicKey publicKey;

    /** 解析后的私钥对象 */
    private volatile PrivateKey privateKey;

    /**
     * 应用启动阶段尝试预加载密钥对；若配置未下发（例如本地开发环境尚未申请证书），
     * 仅记录警告日志而不阻断启动，实际调用 encrypt/decrypt 时再抛出明确的业务异常。
     */
    @PostConstruct
    public void init() {
        try {
            if (cryptoProperties.getRsaPublicKey() != null && !cryptoProperties.getRsaPublicKey().isBlank()) {
                this.publicKey = loadPublicKey(cryptoProperties.getRsaPublicKey());
            }
            if (cryptoProperties.getRsaPrivateKey() != null && !cryptoProperties.getRsaPrivateKey().isBlank()) {
                this.privateKey = loadPrivateKey(cryptoProperties.getRsaPrivateKey());
            }
        } catch (Exception e) {
            log.warn("RSA 密钥对预加载失败，加解密功能暂不可用，请检查 alphaforge.crypto 配置：{}", e.getMessage());
        }
    }

    @Override
    public String encrypt(String plainText) {
        if (publicKey == null) {
            throw new BusinessException("RSA 公钥未配置，无法执行加密操作，请检查 alphaforge.crypto.rsa-public-key 配置");
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, publicKey);
            byte[] cipherBytes = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(cipherBytes);
        } catch (Exception e) {
            log.error("RSA 加密失败", e);
            throw new BusinessException("密钥加密失败：" + e.getMessage());
        }
    }

    @Override
    public String decrypt(String cipherTextBase64) {
        if (privateKey == null) {
            throw new BusinessException("RSA 私钥未配置，无法执行解密操作，请检查 alphaforge.crypto.rsa-private-key 配置");
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, privateKey);
            byte[] plainBytes = cipher.doFinal(Base64.getDecoder().decode(cipherTextBase64));
            return new String(plainBytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("RSA 解密失败", e);
            throw new BusinessException("密钥解密失败：" + e.getMessage());
        }
    }

    private PublicKey loadPublicKey(String base64Key) throws Exception {
        byte[] keyBytes = Base64.getDecoder().decode(base64Key);
        X509EncodedKeySpec spec = new X509EncodedKeySpec(keyBytes);
        return KeyFactory.getInstance(ALGORITHM).generatePublic(spec);
    }

    private PrivateKey loadPrivateKey(String base64Key) throws Exception {
        byte[] keyBytes = Base64.getDecoder().decode(base64Key);
        PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(keyBytes);
        return KeyFactory.getInstance(ALGORITHM).generatePrivate(spec);
    }
}
```

### `src/main/java/com/alphaforge/execution/service/impl/PnLAuditorImpl.java`
```java
package com.alphaforge.execution.service.impl;

import com.alphaforge.execution.config.TradeProperties;
import com.alphaforge.execution.entity.OrderHistory;
import com.alphaforge.execution.enums.TradeMode;
import com.alphaforge.execution.mapper.OrderHistoryMapper;
import com.alphaforge.execution.service.PnLAuditor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

/**
 * 收益审计计算器实现。
 * 计费口径：以卖出成交金额（sellPrice * quantity）为基数，按 {@link TradeProperties#getFeeRate()}
 * 计提千分之一摩擦手续费；净收益 = 卖出金额 - 买入金额 - 手续费；收益率 = 净收益 / 买入金额 * 100%。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PnLAuditorImpl implements PnLAuditor {

    /** 金额类字段统一保留 8 位小数，与 positions/order_history 表的 DECIMAL(20,8) 精度对齐 */
    private static final int AMOUNT_SCALE = 8;

    /** 收益率保留 4 位小数，与 order_history.profit_rate 的 DECIMAL(10,4) 精度对齐 */
    private static final int RATE_SCALE = 4;

    private final OrderHistoryMapper orderHistoryMapper;
    private final TradeProperties tradeProperties;

    @Override
    public OrderHistory auditAndRecord(Long userId, String asset, LocalDateTime buyTime, LocalDateTime sellTime,
                                        BigDecimal buyPrice, BigDecimal sellPrice, BigDecimal quantity,
                                        TradeMode tradeMode, Integer votingWindowsConfirmed, Integer votingWindowsTotal) {
        BigDecimal buyAmount = buyPrice.multiply(quantity);
        BigDecimal sellAmount = sellPrice.multiply(quantity);

        // 摩擦交易手续费：按卖出成交金额的千分之一计提
        BigDecimal feeAmount = sellAmount.multiply(tradeProperties.getFeeRate())
                .setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);

        // 绝对净收益（USDT）= 卖出金额 - 买入金额 - 手续费
        BigDecimal netProfit = sellAmount.subtract(buyAmount).subtract(feeAmount)
                .setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);

        // 收益率（%）= 净收益 / 买入金额 * 100，买入金额为0时（理论上不应发生）兜底为0，避免除零异常
        BigDecimal profitRate = buyAmount.compareTo(BigDecimal.ZERO) == 0
                ? BigDecimal.ZERO
                : netProfit.divide(buyAmount, RATE_SCALE + 4, RoundingMode.HALF_UP)
                        .multiply(new BigDecimal("100"))
                        .setScale(RATE_SCALE, RoundingMode.HALF_UP);

        OrderHistory record = new OrderHistory();
        record.setUserId(userId);
        record.setAsset(asset);
        record.setBuyTime(buyTime);
        record.setSellTime(sellTime);
        record.setBuyPrice(buyPrice.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP));
        record.setSellPrice(sellPrice.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP));
        record.setQuantity(quantity.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP));
        record.setTradeMode(tradeMode);
        record.setFeeAmount(feeAmount);
        record.setNetProfit(netProfit);
        record.setProfitRate(profitRate);
        record.setVotingWindowsConfirmed(votingWindowsConfirmed);
        record.setVotingWindowsTotal(votingWindowsTotal);

        orderHistoryMapper.insert(record);

        // 强制记录本次信号所基于的共振投票窗体数，供异常回撤发生时作为风控熔断的审计依据
        String votingStreak = (votingWindowsConfirmed == null || votingWindowsTotal == null)
                ? "N/A"
                : votingWindowsConfirmed + "/" + votingWindowsTotal;
        log.info("收益审计完成：userId={}, asset={}, netProfit={} USDT, profitRate={}%, voting_streak={}",
                userId, asset, netProfit, profitRate, votingStreak);
        return record;
    }
}
```

### `src/main/java/com/alphaforge/execution/service/impl/StrategyProfileServiceImpl.java`
```java
package com.alphaforge.execution.service.impl;

import com.alphaforge.execution.entity.UserStrategy;
import com.alphaforge.execution.enums.AssetProfile;
import com.alphaforge.execution.exception.BusinessException;
import com.alphaforge.execution.mapper.UserStrategyMapper;
import com.alphaforge.execution.service.StrategyProfileService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Set;

/**
 * 资产画像标签路由服务实现。
 * CORE（主流资产，敏感发现优先）与 MEME（高波动妖币，安全逃顶优先）的推荐参数互相冲突，
 * 本实现在写入前强制执行边界校验，拒绝任何跨画像混用的参数组合。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StrategyProfileServiceImpl implements StrategyProfileService {

    /** 内置主流资产白名单：命中则默认判定为 CORE，其余一律判定为 MEME */
    private static final Set<String> CORE_ASSET_WHITELIST = Set.of("BTC", "ETH");

    /** CORE 画像推荐预设：敏感度优先 */
    private static final BigDecimal CORE_WEIGHT_A = new BigDecimal("0.800");
    private static final BigDecimal CORE_WEIGHT_B = new BigDecimal("0.200");
    private static final int CORE_HYSTERESIS_WINDOW = 2;

    /** MEME 画像推荐预设：安全逃顶优先 */
    private static final BigDecimal MEME_WEIGHT_A = new BigDecimal("0.050");
    private static final BigDecimal MEME_WEIGHT_B = new BigDecimal("0.950");
    private static final int MEME_HYSTERESIS_WINDOW = 4;

    /** 权重之和允许的浮点误差容限 */
    private static final BigDecimal WEIGHT_SUM_TOLERANCE = new BigDecimal("0.001");

    /** CORE 画像的迟滞窗口合法区间（覆盖研发层3年/9年回测中2->4的漂移带，超出则视为过拟合风险） */
    private static final int CORE_WINDOW_MIN = 1;
    private static final int CORE_WINDOW_MAX = 3;

    /** MEME 画像的迟滞窗口合法区间 */
    private static final int MEME_WINDOW_MIN = 3;
    private static final int MEME_WINDOW_MAX = 6;

    private final UserStrategyMapper userStrategyMapper;

    @Override
    public UserStrategy resolveOrInitProfile(Long userId, String asset, AssetProfile inferredProfile) {
        UserStrategy existing = findExisting(userId, asset);
        if (existing != null) {
            if (existing.getAssetProfile() != inferredProfile) {
                log.warn("资产画像与已建档记录不一致，本次交易沿用已建档画像，不做静默改写："
                                + "userId={}, asset={}, 已建档={}, 本次推断={}",
                        userId, asset, existing.getAssetProfile(), inferredProfile);
            }
            return existing;
        }
        UserStrategy created = buildPreset(userId, asset, inferredProfile);
        userStrategyMapper.insert(created);
        log.info("资产画像路由自动建档：userId={}, asset={}, profile={}, weightA={}, weightB={}, hysteresisWindow={}",
                userId, asset, created.getAssetProfile(), created.getWeightA(), created.getWeightB(),
                created.getHysteresisWindow());
        return created;
    }

    @Override
    public UserStrategy saveProfile(Long userId, String asset, AssetProfile profile,
                                     BigDecimal weightA, BigDecimal weightB, Integer hysteresisWindow) {
        BigDecimal finalWeightA = weightA != null ? weightA : defaultWeightA(profile);
        BigDecimal finalWeightB = weightB != null ? weightB : defaultWeightB(profile);
        Integer finalWindow = hysteresisWindow != null ? hysteresisWindow : defaultWindow(profile);

        validateBoundary(profile, finalWeightA, finalWeightB, finalWindow);

        UserStrategy existing = findExisting(userId, asset);
        UserStrategy target = existing != null ? existing : new UserStrategy();
        target.setUserId(userId);
        target.setAsset(asset);
        target.setAssetProfile(profile);
        target.setWeightA(finalWeightA);
        target.setWeightB(finalWeightB);
        target.setHysteresisWindow(finalWindow);

        if (existing != null) {
            userStrategyMapper.updateById(target);
        } else {
            userStrategyMapper.insert(target);
        }
        log.info("资产画像路由已保存：userId={}, asset={}, profile={}, weightA={}, weightB={}, hysteresisWindow={}",
                userId, asset, profile, finalWeightA, finalWeightB, finalWindow);
        return target;
    }

    @Override
    public AssetProfile inferDefaultProfile(String asset) {
        return CORE_ASSET_WHITELIST.contains(asset.toUpperCase()) ? AssetProfile.CORE : AssetProfile.MEME;
    }

    /**
     * 边界校验：拒绝跨画像混用参数。
     * CORE 拦截 weightA 过低（不能带 MEME 式的高抗洗盘权重）；
     * MEME 拦截 weightB 过低（不能带 CORE 式的高敏感度权重）；
     * 权重之和必须为1；迟滞窗口必须落在对应画像的合法区间内。
     */
    private void validateBoundary(AssetProfile profile, BigDecimal weightA, BigDecimal weightB, Integer hysteresisWindow) {
        BigDecimal sum = weightA.add(weightB);
        if (sum.subtract(BigDecimal.ONE).abs().compareTo(WEIGHT_SUM_TOLERANCE) > 0) {
            throw new BusinessException("weightA + weightB 必须约等于1，当前=" + sum);
        }

        if (profile == AssetProfile.CORE) {
            if (weightA.compareTo(new BigDecimal("0.5")) < 0) {
                throw new BusinessException("CORE画像要求敏感度优先，weightA不得低于0.5，拒绝混用MEME参数：当前weightA=" + weightA);
            }
            if (hysteresisWindow < CORE_WINDOW_MIN || hysteresisWindow > CORE_WINDOW_MAX) {
                throw new BusinessException("CORE画像迟滞窗口必须落在[" + CORE_WINDOW_MIN + "," + CORE_WINDOW_MAX
                        + "]区间内，拒绝混用：当前=" + hysteresisWindow);
            }
        } else {
            if (weightB.compareTo(new BigDecimal("0.5")) < 0) {
                throw new BusinessException("MEME画像要求安全逃顶优先，weightB不得低于0.5，拒绝混用CORE参数：当前weightB=" + weightB);
            }
            if (hysteresisWindow < MEME_WINDOW_MIN || hysteresisWindow > MEME_WINDOW_MAX) {
                throw new BusinessException("MEME画像迟滞窗口必须落在[" + MEME_WINDOW_MIN + "," + MEME_WINDOW_MAX
                        + "]区间内，拒绝混用：当前=" + hysteresisWindow);
            }
        }
    }

    private UserStrategy buildPreset(Long userId, String asset, AssetProfile profile) {
        UserStrategy strategy = new UserStrategy();
        strategy.setUserId(userId);
        strategy.setAsset(asset);
        strategy.setAssetProfile(profile);
        strategy.setWeightA(defaultWeightA(profile));
        strategy.setWeightB(defaultWeightB(profile));
        strategy.setHysteresisWindow(defaultWindow(profile));
        return strategy;
    }

    private BigDecimal defaultWeightA(AssetProfile profile) {
        return profile == AssetProfile.CORE ? CORE_WEIGHT_A : MEME_WEIGHT_A;
    }

    private BigDecimal defaultWeightB(AssetProfile profile) {
        return profile == AssetProfile.CORE ? CORE_WEIGHT_B : MEME_WEIGHT_B;
    }

    private int defaultWindow(AssetProfile profile) {
        return profile == AssetProfile.CORE ? CORE_HYSTERESIS_WINDOW : MEME_HYSTERESIS_WINDOW;
    }

    private UserStrategy findExisting(Long userId, String asset) {
        return userStrategyMapper.selectOne(
                Wrappers.<UserStrategy>lambdaQuery()
                        .eq(UserStrategy::getUserId, userId)
                        .eq(UserStrategy::getAsset, asset)
        );
    }
}
```

## 十一、Controller 层 —— controller/

### `src/main/java/com/alphaforge/execution/controller/MarketDataController.java`
```java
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
```

### `src/main/java/com/alphaforge/execution/controller/SignalController.java`
```java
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
```

### `src/main/java/com/alphaforge/execution/controller/StrategyController.java`
```java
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
```

## 十二、异常处理 —— exception/

### `src/main/java/com/alphaforge/execution/exception/BusinessException.java`
```java
package com.alphaforge.execution.exception;

import lombok.Getter;

/**
 * 业务异常：用于承载可预期的业务规则校验失败场景（如状态机非法流转、密钥未配置等），
 * 由 {@link com.alphaforge.execution.exception.GlobalExceptionHandler} 统一捕获并转换为标准响应体。
 */
@Getter
public class BusinessException extends RuntimeException {

    /** 业务错误码 */
    private final int code;

    public BusinessException(String message) {
        super(message);
        this.code = -1;
    }

    public BusinessException(int code, String message) {
        super(message);
        this.code = code;
    }
}
```

### `src/main/java/com/alphaforge/execution/exception/GlobalExceptionHandler.java`
```java
package com.alphaforge.execution.exception;

import com.alphaforge.execution.dto.ApiResponse;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理器：统一拦截 Controller 层抛出的异常，转换为标准 {@link ApiResponse} 响应体，
 * 避免异常堆栈直接暴露给调用方（Python 策略端 / 前端看板）。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 业务异常：预期内的规则校验失败，直接返回业务错误信息。
     */
    @ExceptionHandler(BusinessException.class)
    public ApiResponse<Void> handleBusinessException(BusinessException e) {
        log.warn("业务异常：{}", e.getMessage());
        return ApiResponse.fail(e.getCode(), e.getMessage());
    }

    /**
     * 请求体参数校验失败（@Valid 触发）。
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ApiResponse<Void> handleValidException(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(error -> error.getField() + "：" + error.getDefaultMessage())
                .orElse("请求参数校验失败");
        log.warn("参数校验失败：{}", message);
        return ApiResponse.fail(message);
    }

    /**
     * 请求参数约束校验失败（@Validated 触发）。
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ApiResponse<Void> handleConstraintViolation(ConstraintViolationException e) {
        log.warn("请求参数约束校验失败：{}", e.getMessage());
        return ApiResponse.fail(e.getMessage());
    }

    /**
     * 兜底异常处理：未被预期到的系统级异常，避免服务对外暴露内部实现细节。
     */
    @ExceptionHandler(Exception.class)
    public ApiResponse<Void> handleUnexpectedException(Exception e) {
        log.error("系统异常", e);
        return ApiResponse.fail("系统内部异常，请联系管理员");
    }
}
```

## 十三、工具类 —— util/

### `src/main/java/com/alphaforge/execution/util/BinanceSignatureUtil.java`
```java
package com.alphaforge.execution.util;

import com.alphaforge.execution.exception.BusinessException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

/**
 * 币安请求签名工具类：统一封装 HMAC-SHA256 签名算法，供账户查询、下单等所有需要签名的请求复用，
 * 避免签名逻辑在多个 Service 中重复实现造成的不一致风险。
 */
public final class BinanceSignatureUtil {

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private BinanceSignatureUtil() {
    }

    /**
     * 使用币安要求的 HMAC-SHA256 算法对请求参数签名。
     *
     * @param data      待签名的原始查询字符串
     * @param secretKey 用户币安 SecretKey 明文（调用方需已完成 RSA 解密）
     * @return 十六进制格式的签名结果
     */
    public static String sign(String data, String secretKey) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secretKey.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            byte[] hash = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new BusinessException("币安请求签名失败：" + e.getMessage());
        }
    }
}
```

## 十四、启动类

```java
package com.alphaforge.execution;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * AlphaForge-Lite 交易执行服务启动类。
 * 与 Python 策略大脑通过 REST 信号接口对接，承担多租户 SaaS 场景下的模拟盘/实盘双模交易执行、
 * 资产对账与收益审计职责。
 */
@SpringBootApplication
@MapperScan("com.alphaforge.execution.mapper")
public class ExecutionServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ExecutionServiceApplication.class, args);
    }
}
```

---

## 十五、设计说明

### 15.1 状态机与信号流转

```
Python 策略大脑（全市场扫描）
        │  POST /api/v1/signals/trigger（含可选 averageVolume / votingWindowsConfirmed / votingWindowsTotal）
        ▼
SignalController ──► SignalDispatchService（按 asset 广播给所有 ACTIVE 租户 / 或指定 targetUserId）
        │                构建 SignalContext(averageVolume24h, votingWindowsConfirmed, votingWindowsTotal)
        │
        ├─ state = DISCOVERY ──► OrderExecutionEngine.executeBuy(userId, asset, price)
        │                              │
        │                              ├─ StrategyProfileService.resolveOrInitProfile：解析/建档CORE或MEME画像
        │                              ├─ SIMULATION：本地虚拟撮合，扣减 user_virtual_account
        │                              └─ REAL_PLAY：BinanceOrderGateway 预留币安 REST 市价买单
        │                              → positions 行 upsert，state 置为 RUNNING
        │
        ├─ state = RUNNING   ──► 仅同步 positions.state，不触发资金变更
        │
        ├─ state = EXIT      ──► OrderExecutionEngine.executeSell(userId, asset, price, position, context)
        │                              │
        │                              ├─ SIMULATION：本地虚拟撮合，即时全额成交，同步收尾
        │                              └─ REAL_PLAY：委托 TwapExecutionEngine 异步TWAP拆单（严禁一把梭市价单）
        │                                     ├─ 按 averageVolume24h 计算切片数N（[minSlices,maxSlices]区间）
        │                                     ├─ 5-15分钟窗口内均匀调度N个子订单
        │                                     ├─ 全部成交后计算VWAP，PnLAuditor审计，清空持仓
        │                                     └─ 收尾看门狗：超时未收尾则强制解除inFlight锁死（不代为记账）
        │                              → PnLAuditor 计提手续费、计算净收益/收益率、强制记录voting_streak，写入 order_history
        │
        └─ state = SLEEP     ──► 忽略
```

### 15.2 三条防御性架构红线的落地方式

**红线一：TWAP 拆单（对冲研发层缺乏微观盘口深度）**
- `TwapExecutionEngine.computeSliceCount()`：根据 `averageVolume24h × maxParticipationRatio` 计算单笔切片上限，反推所需切片数，约束在 `[minSlices, maxSlices]`（默认[3,10]）区间；均量缺失时保守取 `minSlices`，即便如此也绝不会退化为单笔市价单。
- `computeWindowMillis()`：按切片数在 `[windowMinMinutes, windowMaxMinutes]`（默认[5,15]分钟）区间线性插值执行窗口。
- 全部切片通过 `ScheduledExecutorService` 异步滑入市场，成交后按 VWAP（成交量加权平均价）汇总记账，而非任意单笔价格。
- **已知局限（自检发现）**：`OrderExecutionEngine.executeSell` 对REAL_PLAY分支的锁只保护"发起TWAP"的瞬间，真正的收尾在数分钟后由调度线程重新加锁完成，中间的"锁真空期"由 `inFlight` 标记防重入。为防止该标记因异常永久卡死仓位，追加了 `watchdogSelfHeal`：超过"预期窗口时长+2分钟宽限"仍未收尾则强制解除标记（但不代为清仓、不代为记账，只解除卡死，交由人工核对）。

**红线二：资产画像标签路由（CORE主流币 vs MEME妖币，参数互斥不可混用）**
- `StrategyProfileService.inferDefaultProfile()`：内置白名单（BTC、ETH）判定CORE，其余判定MEME。
- `resolveOrInitProfile()`：建仓前自动解析/建档 `user_strategies` 行，供 `OrderExecutionEngine.executeBuy` 审计记录。
- `saveProfile()` + `validateBoundary()`：显式配置画像参数时强制校验——CORE要求 `weightA≥0.5` 且迟滞窗口∈[1,3]；MEME要求 `weightB≥0.5` 且迟滞窗口∈[3,6]；`weightA+weightB` 必须约等于1；任一条件不满足直接抛 `BusinessException` 拒绝写入，从数据库层面杜绝跨画像混用参数。
- CORE预设：weightA=0.800 / weightB=0.200 / 迟滞窗口=2；MEME预设：weightA=0.050 / weightB=0.950 / 迟滞窗口=4，与研发层回测校准值一致。

**红线三：多窗体投票共振审计**
- `SignalRequest` 新增 `votingWindowsConfirmed` / `votingWindowsTotal` 可选字段，随信号一并推送。
- `SignalContext` 记录类在 `SignalDispatchService -> OrderExecutionEngine -> TwapExecutionEngine/PnLAuditor` 之间透传，避免为每个新增信号字段新增方法重载。
- `PnLAuditor.auditAndRecord` 强制在完成手续费与净收益计算后打印 `voting_streak={confirmed}/{total}`（缺失时打印 `N/A`），并将两个字段持久化进 `order_history.voting_windows_confirmed` / `voting_windows_total`，作为异常回撤时的风控熔断审计依据。

### 15.3 并发安全设计

- `TradeLockRegistry`：全局唯一的锁注册表，`ConcurrentHashMap<String, ReentrantLock>`，key=`userId:asset`，被 `OrderExecutionEngine` 与 `TwapExecutionEngine` 共同复用，杜绝同一持仓被两条链路同时修改。
- 经过审查，代码中不存在任何"持有锁A时同步申请锁B"的嵌套加锁路径，因此不存在锁顺序死锁。
- `TwapExecutionEngine.inFlight`：`ConcurrentHashMap<String,Boolean>` + `putIfAbsent` 原子判重，防止同一持仓的清仓任务尚未结束时被重复EXIT信号二次受理（会导致超卖）。
- `SignalDispatchService.safeExecute`：单租户执行异常隔离，一个用户下单失败不影响同批次其他用户。
- **已知未做的事（如实记录）**：`TradeLockRegistry` 的锁对象没有淘汰机制，长期运行下会随"用户+资产"组合数量缓慢增长；量级可接受（十万级Lock对象约几MB），但不是"零遗留设计"，留作后续优化项。

### 15.4 资金与收益计算口径

（与v1.0主体一致，未变更）建仓资金比例由 `alphaforge.trade.buy-ratio` 驱动；手续费 = 卖出成交金额 × `fee-rate`（默认千分之一）；净收益 = 卖出金额 − 买入金额 − 手续费；收益率 = 净收益 ÷ 买入金额 × 100%。TWAP场景下"卖出金额"改为全部切片的成交量加权平均价（VWAP）× 总成交数量。

### 15.5 安全与密钥管理（本轮新增说明）

- `application.yml` 中的 RSA 密钥与数据库密码均已改为 `${VAR:CHANGE_ME_...}` 占位形式，仓库中不含任何真实可用密钥。
- 本地开发的真实密钥对存放于 `.env.local`（已加入 `.gitignore`，不会被提交），需要本地联调时 `source .env.local` 后再启动应用。

---

## 十六、交割报告

| 项目 | 状态 |
|---|---|
| 数据库表结构（schema.sql，7张表：含新增 user_strategies，order_history新增投票审计字段） | 已完成 |
| 域模型与枚举（MarketState / TradeMode / UserStatus / AssetProfile + 6个实体类） | 已完成 |
| RSA 非对称加解密服务（CryptoService） | 已完成 |
| 资产对账服务（BinanceAccountService，模拟/实盘双链路） | 已完成 |
| 双模交易执行引擎（OrderExecutionEngine，细粒度并发锁，已重构复用TradeLockRegistry/BinanceOrderGateway） | 已完成 |
| 收益审计模块（PnLAuditor，含投票共振强制记录） | 已完成 |
| 信号接收中心（SignalController + SignalDispatchService） | 已完成 |
| 前端看板 API 适配层（MarketDataController + 6个DTO） | 已完成 |
| TWAP拆单执行引擎（TwapExecutionEngine，含收尾看门狗自愈机制） | 已完成 |
| 资产画像标签路由（StrategyProfileService + StrategyController） | 已完成 |
| mybatis-spring与Spring 6.1兼容性修复 | 已完成 |
| 全局异常处理 + 启动类 | 已完成 |
| `mvn -o compile` 编译验证 | BUILD SUCCESS |
| 应用实际启动验证（连接MySQL、Tomcat启动） | 已验证通过 |

全部代码已按 Controller -> Service -> Mapper 标准分层架构原生编写完成，无省略、无伪代码，本地编译并实际启动验证通过。请审查官验收。

---

## 附：2026-12-16 业务逻辑审计修复（追加章节，上文源码快照未逐一同步，以 src/ 为准）

1. `TwapExecutionEngine`：子订单失败/部分成交不再"按参考价兜底记账"为已成交；收尾只对真实成交数量做收益审计，
   未成交数量保留在持仓中（状态不变）并打 ERROR 日志待人工核对，避免持仓被清零而真实币仍在账户里。
2. `OrderExecutionEngine.executeSell`：拿到"用户+资产"锁后按主键重新读取持仓，防止重复/并发 EXIT 信号按旧快照重复卖出、重复回款。
3. `BinanceAccountServiceImpl` + `UserVirtualAccountMapper`：虚拟余额增减改为单条条件 UPDATE 原子执行
   （交易锁粒度是用户+资产，同一用户不同资产会并发修改同一行余额）。
4. 实盘建仓金额改用 USDT 可用余额（free），不再把挂单占用的 locked 算进去（新增 `getRealWalletUsdtFreeBalance`）。
5. 复用持仓行重新建仓时重置 `created_time`，保证 `order_history.buy_time` 是本轮建仓时间。
6. `BinanceOrderGatewayImpl`：下单数量/金额用 `toPlainString()`，避免科学计数法导致拒单。
7. 新增 `src/test`：上述 1/2/3/5 的单元测试（Mockito，不依赖数据库）。
