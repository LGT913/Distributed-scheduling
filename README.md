# 分布式爬虫调度平台

基于 **Spring Boot 3.2 + Redis Stream + RabbitMQ + MySQL** 的异步爬虫调度系统。
覆盖任务提交 → 去重 → 限流 → 抓取 → 结果落库 → 可靠投递 → 实时监控的完整链路。

![项目演示](docs/video/项目演示预览.gif)

> 动图为 34 秒精华版（800×450）；完整 78 秒演示见 [docs/video/项目工作流演示.mp4](docs/video/项目工作流演示.mp4)。

## 功能特性

| 能力 | 实现方式 | 解决的问题 |
|---|---|---|
| 任务接入 | `POST /api/tasks` 批量提交（单次 ≤ 50），URL 规范化 | 统一入口，避免重复与非法地址 |
| URL 去重 | Redisson 布隆过滤器预过滤 + `url_hash` 唯一索引兜底 | 高频重复提交不穿透到数据库，且不误判丢失任务 |
| 异步执行 | Redis Stream 消费组 `crawler-workers` + 可调线程池 | 削峰、解耦、可横向扩容 Worker |
| 域名限流 | Redis Lua 滑动窗口，按 domain 计数 | 防止对单站点压力过大被封禁 |
| SSRF 防护 | 协议/端口白名单 + DNS 解析后私网网段拦截 + 重定向逐跳校验 | 阻止内网探测与元数据接口访问 |
| 失败重试 | 重试计数 + 延迟队列 `crawler:delay:task` | 临时故障自动恢复，超限进入失败态 |
| 可靠投递 | Outbox 表 + RabbitMQ `crawler.result.queue` + 死信队列 | 数据库与消息最终一致，消费失败可追踪重放 |
| 结果幂等 | 消费端唯一键 + AUTO ack | 重复投递不产生重复结果 |
| 管理安全 | `X-Admin-Token` 常量时间比较、无状态鉴权、管理接口限流 | 管理面不裸奔，未授权请求不消耗配额 |
| 实时监控 | 快照服务 + WebSocket 2 秒推送 + Vue3/ECharts 面板 | 一屏看清积压、线程池与任务状态 |
| 工程化 | Docker Compose、健康检查、P3C PMD 门禁、测试隔离 | 一键起环境，质量可回归 |

## 系统架构

```mermaid
flowchart LR
    U[客户端 / 监控页面] -->|POST /api/tasks| A[Spring Boot 应用]
    A -->|布隆过滤 + 唯一索引| M[(MySQL)]
    A -->|XADD| S[(Redis Stream)]
    S -->|消费组| W[Worker 线程池]
    W -->|抓取| T[目标站点]
    W -->|写结果 + Outbox| M
    O[Outbox Relay] -->|投递| Q[RabbitMQ crawler.result.queue]
    M -.扫描 PENDING.-> O
    Q -->|AUTO ack / 幂等| R[结果消费者]
    R -->|落库| M
    A -->|WebSocket 2s| U
```

主链路：`crawl_task` → Redis Stream → Worker → `crawl_result` + `outbox_event` → RabbitMQ → 结果消费（唯一键幂等）。
链路断开时 Outbox 保留 `PENDING`，恢复后自动补投，不丢数据。

## 技术栈

| 层次 | 选型 |
|---|---|
| 语言/框架 | Java 17、Spring Boot 3.2.12 |
| 持久化 | MySQL 8、MyBatis-Plus、Flyway |
| 缓存/队列 | Redis 8、Redisson、Redis Stream |
| 消息 | RabbitMQ 3（Topic Exchange + DLQ） |
| 抓取 | Jsoup + OkHttp，自研 SSRF 校验 |
| 安全 | Spring Security 6 无状态过滤器链 |
| 前端 | Vue 3 全局版 + ECharts（本地静态资源，无 Node 构建） |
| 交付 | Docker Compose、宿主机 Maven 构建 + JRE 运行镜像 |
| 质量 | JUnit 5、P3C PMD 2.1.1（`process-classes` 门禁） |

## 快速开始

**前置条件**：JDK 17+、Docker Desktop、PowerShell 或 Bash。

1）在仓库根目录创建 `.env`：

```dotenv
MYSQL_ROOT_PASSWORD=change_me
MQ_PASSWORD=change_me
CS_ADMIN_TOKEN=请替换为至少24位的随机令牌
```

2）一键启动（首次会构建应用镜像）：

```bash
docker compose up -d --build
```

3）确认状态与健康检查：

```bash
docker compose ps
curl http://localhost:8080/actuator/health
```

4）打开监控面板 `http://localhost:8080/`，输入 `CS_ADMIN_TOKEN` 登录。

5）提交一条任务并查询结果：

```bash
curl -X POST http://localhost:8080/api/tasks \
  -H "X-Admin-Token: $CS_ADMIN_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"urls":["https://example.com/"]}'
```

**本地开发**：先用 compose 只启动中间件，再运行应用（端口与 compose 保持一致）：

```bash
docker compose up -d cs-mysql cs-redis cs-rabbitmq
cd scheduler && ./mvnw spring-boot:run   # Windows 使用 .\mvnw.cmd
```

## 服务与端口

| 服务 | 容器 | 宿主机端口 | 说明 |
|---|---|---|---|
| 应用 | `cs-app` | 8080 | API + 监控面板 |
| MySQL | `cs-mysql` | 3307 | 库名 `crawler_scheduler` |
| Redis | `cs-redis` | 6381 | Stream、限流、布隆、票据 |
| RabbitMQ | `cs-rabbitmq` | 5674 / 15674 | AMQP / 管理台（guest） |

所有端口仅绑定 `127.0.0.1`，不对外暴露。

## 主要接口

除 `/actuator/health/**` 外均需请求头 `X-Admin-Token`。

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/tasks` | 批量提交，返回逐条 accepted/skipped/failed |
| GET | `/api/tasks` | 分页查询，支持 `status`、`domain` 精确筛选 |
| GET | `/api/tasks/{id}` | 任务详情 |
| POST | `/api/tasks/{id}/cancel` | 取消未完成任务 |
| GET | `/api/executor/stats` | 线程池运行指标 |
| POST | `/api/admin/executor/thread-pool` | 动态调整核心/最大线程数 |
| GET | `/api/monitor/snapshot` | 监控快照（与 WS 推送同源） |
| POST | `/api/admin/ws-ticket` | 签发 30 秒一次性 WS 票据 |
| GET | `/actuator/health` | 健康检查（公开） |

## 监控面板

- **认证**：令牌仅存 `sessionStorage`，关闭标签页即失效。
- **KPI**：任务状态分布、Stream/Outbox 积压、线程池队列、限流次数。
- **趋势**：积压与队列的采样曲线，用于判断消费是否跟得上。
- **任务表**：分页、筛选、刷新、取消失败任务。
- **连接态**：区分“数据未变”和“WebSocket 断开”，断线自动重连并重新取票。

无浏览器连接时服务端不做采集，不产生额外查询。

## 配置项

| 变量 | 默认值 | 说明 |
|---|---|---|
| `SERVER_PORT` | 8080 | 应用端口 |
| `MYSQL_HOST` / `MYSQL_PORT` | localhost / 3307 | 数据库地址 |
| `MYSQL_DB` | crawler_scheduler | 库名 |
| `MYSQL_ROOT_PASSWORD` | — | compose 注入为 `SPRING_DATASOURCE_PASSWORD` |
| `MQ_PASSWORD` | — | compose 注入为 `SPRING_RABBITMQ_PASSWORD` |
| `CS_ADMIN_TOKEN` | — | 管理令牌，最少 24 位 |
| `CS_ADMIN_RATE_LIMIT` | 100 | 管理接口每分钟限额 |
| `APP_CRAWLER_ALLOW_PRIVATE_ADDRESS` | false | 是否允许抓取私网地址（默认禁止） |

## 测试与质量门禁

```bash
cd scheduler
./mvnw -o clean test                 # Windows 使用 .\mvnw.cmd；RabbitMQ 监听器默认不启动
./mvnw -o package -DskipTests        # 触发 P3C PMD 检查，要求 0 违规
```

测试使用独立的 `application-test.yml`，不会污染本地队列与 Redis。

## 项目结构

```text
dfp/
├─ scheduler/
│  ├─ src/main/java/com/lgt/scheduler/
│  │  ├─ task/       任务提交、分页、取消
│  │  ├─ worker/     Stream 消费与任务执行
│  │  ├─ crawler/    抓取实现与 SSRF 防护
│  │  ├─ dedup/      布隆过滤器去重
│  │  ├─ limiter/    域名滑动窗口限流
│  │  ├─ messaging/  Outbox、RabbitMQ 拓扑、结果消费
│  │  ├─ monitor/    快照服务与 WebSocket 推送
│  │  └─ config/     线程池、安全、WebSocket 配置
│  └─ src/main/resources/static/   Vue3 + ECharts 前端
├─ docs/             每日工作记录、使用手册、测试与验收报告
├─ docker-compose.yml
└─ scripts/push-to-github.ps1      一键提交并推送
```

## 文档

- [项目使用手册](docs/项目使用手册.md)：完整操作流程、实例与预期结果
- [项目测试](docs/项目测试.md)：测试范围与用例
- [计划](docs/计划.md)：任务拆解与里程碑
- [第五天工作及解决问题](docs/第五天工作及解决问题.md)：安全基线、实时监控、容器化与端到端验收
- [验收报错日志分析报告](docs/验收报错日志分析报告.md)：问题定位与修复记录
- 过程记录：[第一天](docs/第一天工作及解决问题.md)、[第二天](docs/第二天工作及解决问题.md)、[第三天](docs/第三天工作及解决问题.md)、[第四天](docs/第四天工作及解决问题.md)、[第四天前端设计](docs/第四天前端设计文档.md)

## 已知限制

- 线程池参数动态调整仅内存生效，重启后回到配置值。
- 监控快照中的 `executor`/`connections` 是实例级数据，多实例需分别观察。
- WS 票据通过 query 传递，可能被反向代理访问日志记录。
- DNS 校验与实际连接之间存在 TOCTOU 窗口，生产环境需配合网络策略。
