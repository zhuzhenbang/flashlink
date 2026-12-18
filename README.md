# FlashLink —— 高并发短链生成、访问统计与 AI 运营分析平台

基于 **JDK 21 + Spring Boot 3.2.5 + MyBatis-Plus 3.5.7 + MySQL 8.0 + Redis / Redisson 3.27.2 + RocketMQ 4.x + JUC + DeepSeek AI Agent** 构建的高并发短链系统。

项目围绕生产环境高并发读写痛点设计：通过**多级缓存 + 布隆过滤器 + Redisson 分布式锁**保障 302 跳转的高吞吐与防击穿/穿透/雪崩能力；通过 **RocketMQ 异步解耦 + 双层消费幂等**消除热点行锁竞争；通过 **Redis Lua 滑动窗口限流**防刷护盘；并基于 **JDK 21 原生 `HttpClient` + Function Calling + Redis 滑窗记忆 + SSE 流式输出**内嵌企业级 AI 运营分析助手。

---

## 一、 核心技术栈

| 领域 | 技术选型 | 核心用途 |
| :--- | :--- | :--- |
| 基础框架 | JDK 21、Spring Boot 3.2.5、Hutool 5.8.27 | 核心业务开发、MurmurHash3、原生 `HttpClient`、SSE 流式推送 |
| 数据存储 | MySQL 8.0、MyBatis-Plus 3.5.7 | 短链主表与 10 万级访问明细表、覆盖联合索引优化 |
| 缓存与分布式锁 | Redis、Redisson 3.27.2 | 热点跳转缓存、空值缓存、布隆过滤器（100 万容量/1% 误判）、分布式锁 + Watchdog |
| 限流防刷 | Redis + Lua 脚本（`ZSET`） | 原子化滑动窗口限流（创建短链与 AI 接口防刷） |
| 异步削峰 | Apache RocketMQ（Starter 2.3.0） | 跳转链路异步采集中继、消费端 Redis `SETNX` + MySQL `uk_msg_id` 双层幂等 |
| 并发编程 | JUC `ThreadPoolExecutor`、`CompletableFuture` | 自定义 7 参数隔离线程池与 4 路并发报表聚合（3 秒超时控制） |
| AI Agent | DeepSeek / OpenAI-Compatible API + SSE | Function Calling 工具调用、后端参数安全护栏、Redis `LTRIM` 滑窗多轮记忆 |
| 基准压测 | Apache JMeter 5.6.3 | 非 GUI 模式对比压测优化前后真实吞吐与 P95/P99 延迟 |

---

## 二、 系统架构图

```mermaid
flowchart TD
    Client["用户 / 压测客户端 / Web AI 控制台"]

    subgraph WriteFlow["1. 短链生成链路 POST /api/links"]
        W1["Redis Lua 滑动窗口限流 (60s/10次)"] --> W2["MurmurHash3 + Base62 短码"]
        W2 --> W3["MySQL 唯一索引 uk_short_code 冲突加盐重试"]
        W3 --> W4["写入 Redisson 布隆过滤器 + Redis 随机 TTL 预热"]
    end

    subgraph ReadFlow["2. 高并发 302 跳转与异步统计 GET /{shortCode}"]
        R1["Redisson 布隆过滤器拦截非法短码"] --> R2["查询 Redis 热点缓存 / 空值缓存"]
        R2 -- "缓存未命中" --> R3["Redisson 分布式锁 + 双检回源 MySQL"]
        R2 -- "命中" --> R4["返回 HTTP 302 重定向"]
        R3 --> R4
        R4 -. "异步非阻塞发送 (异常降级吞掉)" .-> MQ["RocketMQ: flashlink-access-topic"]
        MQ --> C1["Consumer: Redis SETNX + MySQL uk_msg_id 双层幂等"]
        C1 --> C2["落库 t_link_access_log + 原子累加 total_pv"]
    end

    subgraph StatsAndAi["3. 多维统计报表与 AI 运营 Agent"]
        S1["GET /api/stats/{shortCode}"] --> S2["自定义 statsExecutor + CompletableFuture 4 路聚合"]
        S2 --> DB[("MySQL 8.0 覆盖索引 idx_code_time_os")]
        A1["GET /api/ai/chat/stream (Lua 限流 60s/5次)"] --> A2["Redis List LTRIM 滑窗记忆 (最近 6 条)"]
        A2 --> A3["statsExecutor 异步执行 DeepSeek Function Calling"]
        A3 --> A4["AiAgentToolExecutor 参数强校验安全护栏"]
        A4 --> S2
        A4 --> W2
        A3 --> SSE["SseEmitter 实时流式推送前端 ai.html"]
    end

    Client --> W1
    Client --> R1
    Client --> S1
    Client --> A1
```

---

## 三、 六大核心工程亮点

1. **短码高并发生成与防重**（`ShortCodeUtil`、`ShortLinkServiceImpl`）
   - 采用 **MurmurHash3 32 位哈希 + Base62 编码**生成 6 位短码；并发碰撞时依靠 MySQL `uk_short_code` 唯一索引捕获 `DuplicateKeyException`，自动拼接 UUID 加盐重试（最多 5 次），入库成功后再写入布隆过滤器。
2. **缓存穿透 / 击穿 / 雪崩全链路防护**（`BloomFilterConfig`、`ShortLinkServiceImpl`）
   - **防穿透**：Redisson 分布式布隆过滤器拦截绝大部分非法短码 + 误判短码回源空值写 Redis 短 TTL 兜底。
   - **防击穿**：`RLock` 分布式锁 + 获取锁前后**双检缓存（Double-Check）** + `isHeldByCurrentThread()` 安全解锁，杜绝高并发重建缓存与误删他人锁。
   - **防雪崩**：基础 TTL（30 分钟）叠加 `0~5 分钟` 随机抖动，打散批量过期峰值。
3. **RocketMQ 异步削峰与双层消费幂等**（`LinkAccessEventProducer`、`LinkAccessEventConsumer`）
   - 主跳转链路异步发消息，并吞掉非核心日志发送异常实现优雅降级；
   - 消费端采用 **Redis `SETNX` 判重 + 异常删 Key 允许重试 + MySQL `uk_msg_id` 唯一索引兜底**，确保极端重投下 PV 累加与明细落库依然严格幂等。
4. **Redis + Lua 原子化滑动窗口限流**（`sliding_window_rate_limit.lua`、`SlidingWindowRateLimiter`）
   - 基于 Redis `ZSET` 在单段 Lua 脚本内原子完成 `ZREMRANGEBYSCORE` 清理过期窗口、`ZCARD` 统计计数、`ZADD` 写入当前请求（`member` 采用 `时间戳:UUID` 防并发覆写）及 `PEXPIRE` 续期，保护写接口与大模型接口。
5. **10 万级明细表索引优化与 JUC 并发聚合**（`day1_init.sql`、`ThreadPoolConfig`、`LinkStatsServiceImpl`）
   - 构建 10 万级测试日志表并通过 `EXPLAIN` 验证覆盖联合索引 `idx_code_time_os (short_code, access_time, os)`，消除全表扫描与回表；
   - 手动定义 7 参数 `ThreadPoolExecutor`（核心 4 / 最大 8 / 有界队列 `ArrayBlockingQueue(64)` / `CallerRunsPolicy`），编排 `CompletableFuture.allOf(...).get(3, SECONDS)` 并行汇总 4 维指标。
6. **生产级 AI 运营分析 Agent**（`DeepSeekClient`、`AiOpsAgentService`、`AiAgentToolExecutor`、`AiMemoryService`）
   - **零重型 SDK 耦合**：直接基于 JDK 21 `HttpClient` 实现完整 OpenAI-Compatible Function Calling 两段式编排与 SSE 流式转发；
   - **安全护栏**：坚持 *Never Trust LLM Output*，强制校验与截断 `days`（1~30 天）及 `originUrl`（`http://` 或 `https://` 前缀），防范提示词注入拖垮数据库或生成非法跳转；
   - **线程隔离与滑窗记忆**：借助 `statsExecutor` + `SseEmitter` 释放 Tomcat 线程避免慢 IO 拖垮跳转接口；借助 Redis `List + LTRIM` 锁定最近 6 条上下文并自动续期 30 分钟，防止 Token 成本失控。

---

## 四、 JMeter 真实基准压测对比（基于本机实测数据）

> **压测环境与严谨性配置**：Windows 本机（MySQL 8.0 + Redis + RocketMQ 4.8.0），使用 `bench` Profile 关闭 MyBatis 控制台 `StdOutImpl` 同步打印锁并配置 HikariCP `maximum-pool-size=50`；JMeter 5.6.3 **非 GUI 命令行模式**执行，且所有 302 压测脚本均关闭 `Follow Redirects` 并校验状态码 `302/200`，确保测得纯后端真实处理能力。

### 1. 核心 302 短链跳转链路对比（100 并发线程，Ramp-Up 5s，持续 20s）

| 压测版本 | 20s 总采样数 | 吞吐量 (QPS) | 平均耗时 | P95 耗时 | P99 耗时 | 错误率 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| **V1 优化前基线**（直查 MySQL + 同步落库日志 + 同步更新 PV） | 5,536 | 272.5 req/s | 320.5 ms | 465.0 ms | 519.6 ms | 0.0% |
| **V2 优化后正式版**（布隆过滤器 + Redis 缓存 + RocketMQ 异步） | **254,572** | **12,756.7 req/s** | **6.9 ms** | **9.0 ms** | **10.0 ms** | **0.0%** |
| **优化幅度** | **+45.0x** | **提升 46.8x** | **-97.9%** | **-98.1%** | **-98.1%** | **0 错误** |

> **瓶颈剖析**：V1 同步链路不仅受限于磁盘事务提交，更在压测热点短链时因 `UPDATE t_link SET total_pv = total_pv + 1` 触发严重的 **InnoDB 热点行锁竞争**；改造为 Redis 缓存读 + RocketMQ 异步削峰后，读链路彻底摆脱数据库锁阻塞，吞吐量提升 46.8 倍。

### 2. 多维统计报表链路对比（10 万级明细表，20 并发持续 15s）

| 压测版本 | QPS | 平均耗时 | 中位数 (P50) | P95 耗时 | P99 耗时 | 错误率 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| **V1 单线程串行 4 条 SQL**（`/bench/stats-serial/{shortCode}`） | 3,547.7 req/s | 5.08 ms | 5.0 ms | **6.0 ms** | **7.0 ms** | 0.0% |
| **V2 `CompletableFuture` 4 路并发**（`/api/stats/{shortCode}`） | 3,502.2 req/s | 5.13 ms | **4.0 ms (-20%)** | 14.0 ms | 32.0 ms | 0.0% |

> **真实压测复盘（架构 Trade-off）**：由于表已建立联合索引且 10 万行数据热点页驻留 InnoDB Buffer Pool，单条 SQL 执行已压至 ~1 ms；在此情况下以 20 并发高频访问 `V2`（等效瞬间向最大线程数为 8 的 `statsExecutor` 提交 80 个子任务），线程池队列排队与上下文切换反而推高了 P95/P99 尾延迟。这印证了 **`CompletableFuture` 异步聚合的核心价值在于降低“低中并发 + 重查询 / 跨服务慢 IO”的单次请求 RT，而非无条件提升轻查询高并发下的总吞吐量**。

---

## 五、 核心接口与工程结构

### 核心接口一览

| 方法与路径 | 说明 | 核心机制 |
| :--- | :--- | :--- |
| `POST /api/links` | 创建短链接 | Redis Lua 滑窗限流（60s/10次）+ MurmurHash3 + 冲突加盐 |
| `GET /{shortCode}` | 短链 302 重定向 | 布隆过滤器 + Redis 缓存 + Redisson 锁双检 + RocketMQ 异步统计 |
| `GET /api/stats/{shortCode}?days=7` | 获取多维访问报表 | `CompletableFuture` 4 路并行查询 PV/UV、OS、浏览器、Top5 IP |
| `GET /api/ai/chat/stream` | AI 运营分析助手（SSE） | Redis Lua 限流（60s/5次）+ Function Calling + Redis 滑窗记忆 |
| `GET /ai.html` | 内置 AI 对话控制台 | 原生 `EventSource` SSE 实时展示工具调用过程与流式回答 |

### 目录结构

```text
flashlink
├── benchmark/                             # JMeter 5.6.3 压测脚本（01~03 .jmx）
├── sql/day1_init.sql                      # 建库建表与 10 万级测试数据生成脚本
└── src/main
    ├── java/com/flashlink
    │   ├── ai/                            # AI Agent（DeepSeekClient / 滑窗记忆 / 工具护栏 / SSE 编排）
    │   ├── common/                        # 统一响应、全局异常、Lua 限流器、短码与 UA 解析工具
    │   ├── config/                        # Redisson 布隆过滤器、自定义统计线程池、AI 配置属性
    │   ├── controller/                    # 短链、统计、AI 对话、bench 压测基线对照接口
    │   ├── dto/                           # 请求与响应数据传输对象
    │   ├── entity/                        # t_link 与 t_link_access_log 实体映射
    │   ├── mapper/                        # MyBatis-Plus Mapper 与多维聚合 SQL
    │   ├── mq/                            # RocketMQ 异步生产者与双层幂等消费者
    │   └── service/                       # 短链生成/解析与并发统计核心实现
    └── resources
        ├── application.yml                # 主配置（导入可选 application-local.yml）
        ├── application-local.yml.example  # 本地敏感配置模板
        ├── application-bench.yml          # 压测专用配置（关闭 SQL 控制台锁）
        ├── lua/sliding_window_rate_limit.lua
        └── static/ai.html                 # AI 运营助手前端交互页
```

---

## 六、 本地快速启动与压测复现

### 1. 环境准备
1. 本地启动 **MySQL 8.0**、**Redis**、**RocketMQ 4.x（NameServer `127.0.0.1:9876` + Broker）**。
2. 在 MySQL 中执行 [sql/day1_init.sql](file:///D:/code/flashlink/sql/day1_init.sql) 完成建库建表与 10 万条数据初始化，并补建联合索引 `idx_code_time_os (short_code, access_time, os)`。
3. 复制 [application-local.yml.example](file:///D:/code/flashlink/src/main/resources/application-local.yml.example) 为 `src/main/resources/application-local.yml`（已被 `.gitignore` 忽略，**切勿提交真实密码与 Key**），填入本地 MySQL 密码及大模型 `api-key`。

### 2. 启动与功能体验
- 启动 `FlashLinkApplication`（JDK 21），访问 `http://localhost:8080/ai.html` 即可体验自然语言查报表（如“分析 `code0088` 最近 30 天访问数据并排查异常刷量”）与自动创建短链。

### 3. 复现 JMeter 压测
```powershell
# 1. 添加启动参数 -Dspring.profiles.active=bench 启动应用
# 2. 初始化样本并预热缓存
Invoke-RestMethod -Method Post http://127.0.0.1:8080/bench/init-sample
curl.exe -I http://127.0.0.1:8080/bench01

# 3. 依次运行 JMeter 非 GUI 压测脚本（按顺序执行）
jmeter.bat -n -f -t benchmark\01_redirect_v1_baseline.jmx -l benchmark\results\01_v1.jtl -e -o benchmark\results\report_01_v1
jmeter.bat -n -f -t benchmark\02_redirect_v2_optimized.jmx -l benchmark\results\02_v2.jtl -e -o benchmark\results\report_02_v2
jmeter.bat -n -f -t benchmark\03_stats_v1_vs_v2.jmx -l benchmark\results\03_stats.jtl -e -o benchmark\results\report_03_stats
```
