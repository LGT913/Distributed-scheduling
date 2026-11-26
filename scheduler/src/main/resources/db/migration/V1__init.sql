-- =====================================================================
-- V1: 初始化爬虫调度核心表
-- 约定：时间统一 DATETIME(3)，不使用 TIMESTAMP；不使用外键，关联在应用层保证
-- =====================================================================

CREATE TABLE IF NOT EXISTS crawl_task (
    id             BIGINT        NOT NULL COMMENT '主键，雪花ID',
    canonical_url  VARCHAR(2048) NOT NULL COMMENT '规范化后的URL',
    url_hash       CHAR(64)      NOT NULL COMMENT '规范化URL的SHA-256',
    domain         VARCHAR(255)  NOT NULL COMMENT '规范化域名，用于限流维度',
    status         VARCHAR(16)   NOT NULL COMMENT 'QUEUED/RUNNING/RETRY_WAIT/SUCCESS/FAILED/CANCELLED',
    attempt_count  INT           NOT NULL DEFAULT 0 COMMENT '已尝试次数',
    max_attempts   INT           NOT NULL DEFAULT 3 COMMENT '最大尝试次数',
    next_run_at    DATETIME(3)   NULL COMMENT '下次可执行时间，RETRY_WAIT 时有值',
    worker_id      VARCHAR(64)   NULL COMMENT '当前持有的worker标识',
    lease_until    DATETIME(3)   NULL COMMENT '租约到期时间，RUNNING 时有值',
    last_error     VARCHAR(512)  NULL COMMENT '最后一次失败原因摘要',
    version        INT           NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    created_at     DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at     DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_url_hash (url_hash),
    KEY idx_status_next_run (status, next_run_at),
    KEY idx_status_lease (status, lease_until),
    KEY idx_domain_status (domain, status)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '爬虫任务表（状态机事实源）';

CREATE TABLE IF NOT EXISTS crawl_result (
    id            BIGINT       NOT NULL COMMENT '主键，雪花ID',
    task_id       BIGINT       NOT NULL COMMENT '关联 crawl_task.id',
    title         VARCHAR(512) NULL COMMENT '页面标题',
    content_text  MEDIUMTEXT   NULL COMMENT '正文文本，截断后存储',
    http_status   SMALLINT     NULL COMMENT 'HTTP状态码',
    content_type  VARCHAR(128) NULL COMMENT '响应Content-Type',
    duration_ms   INT          NULL COMMENT '抓取耗时，毫秒',
    fetched_at    DATETIME(3)  NOT NULL COMMENT '抓取时间',
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '入库时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_task_id (task_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '抓取结果表，task_id 唯一保证 MQ 幂等';

CREATE TABLE IF NOT EXISTS outbox_event (
    id            BIGINT       NOT NULL COMMENT '主键，雪花ID',
    aggregate_id  BIGINT       NOT NULL COMMENT '聚合根ID，这里对应 task_id',
    event_type    VARCHAR(64)  NOT NULL COMMENT '事件类型，如 CRAWL_RESULT_READY',
    payload       JSON         NOT NULL COMMENT '事件载荷',
    status        VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/SENT/FAILED',
    retry_count   INT          NOT NULL DEFAULT 0 COMMENT '发布重试次数',
    next_retry_at DATETIME(3)  NULL COMMENT '下次重试时间',
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_status_next_retry (status, next_retry_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = 'Outbox事件表，保证任务状态与MQ发布不丢';