# AlphaForge-Lite 跨窗口接盘清单

## 1. 🚀 进度快照
- Python 策略端（`/d/SOFT/python/AlphaForge-Lite`）：核心模块（状态机、CCS探测、回测主流程、API服务等）已完成。**实测校验**（刚在.venv下跑了一遍 `pytest tests/`）：**42 passed**，非此前口口相传的"34项"，也非其README里写的"35项"（README已过期未更新）。以实测42为准。
- Java v1.0 执行端：**已完成编码并本地编译通过、可正常启动连接MySQL**（不是"准备编码"，是已实现）。当前在此基础上叠加3项策略端移交的防御红线，进度：公共组件已抽取，核心引擎尚未接入（见第4节）。

## 2. 核心交割资产

```sql
CREATE TABLE users (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  username VARCHAR(64) UNIQUE NOT NULL,
  password_hash VARCHAR(128) NOT NULL,
  status VARCHAR(16) DEFAULT 'ACTIVE',
  trade_mode VARCHAR(16) DEFAULT 'SIMULATION',
  created_time DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE user_api_keys (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  binance_api_key VARCHAR(256) NOT NULL,
  binance_secret_key_enc TEXT NOT NULL,   -- RSA加密密文
  is_active TINYINT(1) DEFAULT 1
);

CREATE TABLE positions (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  asset VARCHAR(32) NOT NULL,
  avg_price DECIMAL(20,8) DEFAULT 0,
  quantity DECIMAL(20,8) DEFAULT 0,
  state VARCHAR(16) DEFAULT 'SLEEP',       -- SLEEP/DISCOVERY/RUNNING/EXIT
  trade_mode VARCHAR(16) DEFAULT 'SIMULATION',
  updated_time DATETIME,
  UNIQUE KEY (user_id, asset, trade_mode)
);

CREATE TABLE order_history (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  asset VARCHAR(32) NOT NULL,
  buy_time DATETIME, sell_time DATETIME,
  buy_price DECIMAL(20,8), sell_price DECIMAL(20,8),
  quantity DECIMAL(20,8),
  trade_mode VARCHAR(16),
  fee_amount DECIMAL(20,8), net_profit DECIMAL(20,8), profit_rate DECIMAL(10,4)
);
```

**4类分层职责**（⚠️实际类名是 `CryptoService`，非 `TenantCryptoService`，注意别混淆）：
- `SignalController`：接收Python信号，路由DISCOVERY/RUNNING/EXIT/SLEEP。
- `CryptoService`：RSA非对称加解密用户币安SecretKey。
- `OrderExecutionEngine`：模拟/实盘双模买卖执行，per-用户+资产细粒度锁。
- `PnLAuditor`：清仓瞬间扣千分之一手续费，算净收益/收益率，落库order_history。

## 3. ⚠️ 3大策略红线（研发端移交，代码尚未落地）

| 红线 | 要求 | 状态 |
|---|---|---|
| 缺乏微观深度 | EXIT信号严禁一把梭市价单，按24h均量拆TWAP，5-15分钟滑入 | 未写 |
| 参数画像路由 | `user_strategies`表：CORE(w_a=0.8/w_b=0.2/窗2) vs MEME(w_a=0.05/w_b=0.95/窗4)，拒绝混用 | 未写 |
| 参数漂移审计 | `PnLAuditor`写单时强制日志记录 `voting_streak=X/Y` | 未写 |

已完成的基础设施（为上述3项打地基，已提交编译通过）：
- `util/BinanceSignatureUtil.java`：HMAC-SHA256签名，抽取自重复代码。
- `service/BinanceOrderGateway.java` + Impl：统一市价单下单出口（买/卖复用）。
- `service/TradeLockRegistry.java`：全局 userId:asset 细粒度锁，供TWAP跨调度周期复用。
- `BinanceAccountServiceImpl` 已切到 `BinanceSignatureUtil`，去重完成。

## 4. 🏁 立即启动指令

新窗口接手后**按顺序**写以下5步（对应任务清单 TaskList #13~#17）：

1. **改造 `OrderExecutionEngine`**：把它内部私有的锁Map和`placeMarketOrder`/`sign`私有方法删掉，改用已就绪的 `TradeLockRegistry` 和 `BinanceOrderGateway`。
2. **新写 `service/TwapExecutionEngine.java`**：`executeSellWithTwap(userId, asset, position, referencePrice, averageVolume24h)`，用 `ScheduledExecutorService` 拆N笔子单（N由均量/参与率算，clamp在[3,10]，窗口5-15分钟），全部成交后算VWAP、清仓、调 `PnLAuditor`。`OrderExecutionEngine.executeSell` 在 REAL_PLAY 分支改为异步委托给它（SIMULATION不受影响，保持同步即时成交）。
3. **新写 `enums/AssetProfile.java`（CORE/MEME）+ entity/mapper `UserStrategy`（user_strategies表）+ `service/StrategyProfileService.java`**：`resolveOrInitProfile(userId, asset, profile)` 按预设初始化并校验边界，混用直接抛 `BusinessException`。`executeBuy` 建仓前调用它。
4. **`SignalRequest` 加 `votingWindowsConfirmed`/`votingWindowsTotal` 字段**，`SignalDispatchService`透传给`executeSell`，`PnLAuditor.auditAndRecord`强制打日志 `voting_streak=X/Y`（可选：`order_history`加两列持久化）。
5. **`mvn -o compile` 验证 + 追加进 `java_execution_service_manifest.md`**（不要覆盖已有内容，追加新章节）。

第一步现在就能直接开工：打开 `src/main/java/com/alphaforge/execution/service/OrderExecutionEngine.java`。
