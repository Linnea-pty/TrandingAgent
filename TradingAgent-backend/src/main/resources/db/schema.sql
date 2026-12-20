-- ============================================================
-- 谦价 · 校园二手交易平台 数据库结构（MySQL 8）
-- 由 Spring Boot 启动时自动执行（CREATE TABLE IF NOT EXISTS）
-- ============================================================

CREATE TABLE IF NOT EXISTS users (
    id          VARCHAR(32)  NOT NULL PRIMARY KEY,
    account     VARCHAR(64)  NULL,
    phone       VARCHAR(32)  NULL,
    email       VARCHAR(128) NULL,
    password    VARCHAR(128) NULL,
    name        VARCHAR(64)  NOT NULL,
    college     VARCHAR(64)  NOT NULL DEFAULT '',
    grade       VARCHAR(32)  NOT NULL DEFAULT '',
    credit      INT          NOT NULL DEFAULT 90,
    verified    TINYINT(1)   NOT NULL DEFAULT 0,
    color       VARCHAR(16)  NOT NULL DEFAULT '#00A6B8',
    avatar_url  VARCHAR(512) NULL,
    avatar_key  VARCHAR(512) NULL,
    bio         VARCHAR(512) NOT NULL DEFAULT '',
    joined      VARCHAR(32)  NOT NULL DEFAULT '',
    sold        INT          NOT NULL DEFAULT 0,
    rating      DECIMAL(3,1) NOT NULL DEFAULT 5.0,
    banned      TINYINT(1)   NOT NULL DEFAULT 0,
    role        VARCHAR(16)  NOT NULL DEFAULT 'user',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_users_verified (verified)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS products (
    id              VARCHAR(32)   NOT NULL PRIMARY KEY,
    title           VARCHAR(128)  NOT NULL,
    description     TEXT          NULL,
    price           INT           NOT NULL DEFAULT 0,
    original_price  INT           NOT NULL DEFAULT 0,
    category        VARCHAR(16)   NOT NULL DEFAULT '数码',
    item_condition  VARCHAR(16)   NOT NULL DEFAULT '九成新',
    campus          VARCHAR(32)   NOT NULL DEFAULT '东校区',
    seller_id       VARCHAR(32)   NOT NULL,
    created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    tags            JSON          NULL,
    views           INT           NOT NULL DEFAULT 0,
    likes           INT           NOT NULL DEFAULT 0,
    status          VARCHAR(16)   NOT NULL DEFAULT 'on',
    seed            INT           NOT NULL DEFAULT 0,
    review_reason   VARCHAR(512)  NULL,
    KEY idx_products_status (status),
    KEY idx_products_seller (seller_id),
    KEY idx_products_category (category)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS product_images (
    id               BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    product_id       VARCHAR(32)  NOT NULL,
    object_key       VARCHAR(512) NOT NULL,
    thumb_object_key VARCHAR(512) NULL,
    url              VARCHAR(512) NOT NULL,
    thumb_url        VARCHAR(512) NULL,
    width            INT          NULL,
    height           INT          NULL,
    sort_order       INT          NOT NULL DEFAULT 0,
    created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_product_images_product (product_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS orders (
    id          VARCHAR(32)  NOT NULL PRIMARY KEY,
    product_id  VARCHAR(32)  NOT NULL,
    buyer_id    VARCHAR(32)  NOT NULL,
    seller_id   VARCHAR(32)  NOT NULL,
    price       INT          NOT NULL DEFAULT 0,
    status      VARCHAR(16)  NOT NULL DEFAULT '待确认',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    method      VARCHAR(16)  NOT NULL DEFAULT '校内面交',
    location    VARCHAR(128) NOT NULL DEFAULT '',
    note        VARCHAR(512) NULL,
    reviewed    TINYINT(1)   NOT NULL DEFAULT 0,
    disputed    TINYINT(1)   NOT NULL DEFAULT 0,
    timeline    JSON         NULL,
    KEY idx_orders_buyer (buyer_id),
    KEY idx_orders_seller (seller_id),
    KEY idx_orders_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS wanted (
    id          VARCHAR(32)  NOT NULL PRIMARY KEY,
    title       VARCHAR(128) NOT NULL,
    budget      INT          NOT NULL DEFAULT 0,
    description TEXT         NULL,
    user_id     VARCHAR(32)  NOT NULL,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    category    VARCHAR(16)  NOT NULL DEFAULT '书籍',
    replies     INT          NOT NULL DEFAULT 0,
    status      VARCHAR(16)  NOT NULL DEFAULT '招募中',
    deadline    VARCHAR(32)  NULL,
    KEY idx_wanted_user (user_id),
    KEY idx_wanted_category (category)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS posts (
    id          VARCHAR(32)  NOT NULL PRIMARY KEY,
    title       VARCHAR(128) NOT NULL,
    body        TEXT         NULL,
    user_id     VARCHAR(32)  NOT NULL,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    likes       INT          NOT NULL DEFAULT 0,
    comments    INT          NOT NULL DEFAULT 0,
    topic       VARCHAR(32)  NOT NULL DEFAULT '交易心得',
    media         JSON         NULL,
    monitor_status VARCHAR(16) NOT NULL DEFAULT 'normal',
    monitor_note   VARCHAR(255) NULL,
    KEY idx_posts_topic (topic)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS conversations (
    id          VARCHAR(32)  NOT NULL PRIMARY KEY,
    owner_id    VARCHAR(32)  NOT NULL,
    peer_id     VARCHAR(32)  NOT NULL,
    product_id  VARCHAR(32)  NULL,
    unread      INT          NOT NULL DEFAULT 0,
    peer_unread INT          NOT NULL DEFAULT 0,
    time        VARCHAR(32)  NOT NULL DEFAULT '',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_conv_owner (owner_id),
    UNIQUE KEY uk_conv (owner_id, peer_id, product_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS messages (
    id              BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    conversation_id VARCHAR(32)  NOT NULL,
    sender          VARCHAR(8)   NOT NULL DEFAULT 'me',
    text            TEXT         NULL,
    time            VARCHAR(32)  NOT NULL DEFAULT '',
    card_product_id VARCHAR(32)  NULL,
    image           TINYINT(1)   NOT NULL DEFAULT 0,
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_msg_conv (conversation_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS reviews (
    id          VARCHAR(32)  NOT NULL PRIMARY KEY,
    from_id     VARCHAR(32)  NOT NULL,
    to_id       VARCHAR(32)  NOT NULL,
    order_id    VARCHAR(32)  NOT NULL,
    rating      INT          NOT NULL DEFAULT 5,
    text        TEXT         NULL,
    tags        JSON         NULL,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_reviews_to (to_id),
    KEY idx_reviews_order (order_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS reports (
    id          VARCHAR(32)  NOT NULL PRIMARY KEY,
    type        VARCHAR(16)  NOT NULL DEFAULT '商品',
    target      VARCHAR(255) NOT NULL DEFAULT '',
    reason      VARCHAR(512) NOT NULL DEFAULT '',
    reporter_id VARCHAR(32)  NOT NULL,
    status      VARCHAR(16)  NOT NULL DEFAULT '待处理',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_reports_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS banners (
    id          VARCHAR(32)  NOT NULL PRIMARY KEY,
    title       VARCHAR(128) NOT NULL,
    sub         VARCHAR(255) NOT NULL DEFAULT '',
    tone        VARCHAR(16)  NOT NULL DEFAULT 'teal',
    image_url   VARCHAR(512) NULL,
    on_air      TINYINT(1)   NOT NULL DEFAULT 1,
    sort_order  INT          NOT NULL DEFAULT 0
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS site_settings (
    setting_key   VARCHAR(64)  NOT NULL PRIMARY KEY,
    setting_value VARCHAR(255) NOT NULL DEFAULT ''
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS notices (
    id          VARCHAR(32)  NOT NULL PRIMARY KEY,
    text        VARCHAR(512) NOT NULL,
    time        VARCHAR(32)  NOT NULL DEFAULT '',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS favorites (
    id          BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id     VARCHAR(32) NOT NULL,
    product_id  VARCHAR(32) NOT NULL,
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_fav (user_id, product_id),
    KEY idx_fav_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- ---------------------------------------------------------------- Agent 域

CREATE TABLE IF NOT EXISTS agent_tasks (
    id                  VARCHAR(32)  NOT NULL PRIMARY KEY,
    user_id             VARCHAR(32)  NOT NULL,
    raw_input           VARCHAR(512) NOT NULL,
    title               VARCHAR(128) NOT NULL,
    created_at          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status              VARCHAR(16)  NOT NULL DEFAULT 'clarifying',
    budget              INT          NOT NULL DEFAULT 0,
    deadline            VARCHAR(64)  NOT NULL DEFAULT '',
    category            VARCHAR(16)  NOT NULL DEFAULT '数码',
    needs               JSON         NULL,
    questions           JSON         NULL,
    events              JSON         NULL,
    pickup              JSON         NULL,
    health              JSON         NULL,
    moderation          JSON         NULL,
    recommended_lane_id VARCHAR(32)  NULL,
    order_id            VARCHAR(32)  NULL,
    savings             INT          NOT NULL DEFAULT 0,
    progress            INT          NOT NULL DEFAULT 0,
    suggested_price     INT          NULL,
    suggest_wanted      TINYINT(1)   NOT NULL DEFAULT 0,
    wanted_draft        JSON         NULL,
    KEY idx_task_user (user_id),
    KEY idx_task_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS agent_lanes (
    id          VARCHAR(32) NOT NULL PRIMARY KEY,
    task_id     VARCHAR(32) NOT NULL,
    product_id  VARCHAR(32) NOT NULL,
    seller_id   VARCHAR(32) NOT NULL,
    status      VARCHAR(16) NOT NULL DEFAULT 'running',
    start_price INT         NOT NULL DEFAULT 0,
    target      INT         NOT NULL DEFAULT 0,
    price       INT         NOT NULL DEFAULT 0,
    rounds      INT         NOT NULL DEFAULT 1,
    max_rounds  INT         NOT NULL DEFAULT 8,
    health      JSON        NULL,
    sort_order  INT         NOT NULL DEFAULT 0,
    KEY idx_lane_task (task_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS agent_lane_messages (
    id          VARCHAR(64)  NOT NULL PRIMARY KEY,
    task_id     VARCHAR(32)  NOT NULL,
    lane_id     VARCHAR(32)  NOT NULL,
    sender      VARCHAR(8)   NOT NULL DEFAULT 'agent',
    text        VARCHAR(1024) NULL,
    price       INT          NULL,
    at_label    VARCHAR(32)  NOT NULL DEFAULT '',
    verdict     VARCHAR(16)  NULL,
    check_note  VARCHAR(512) NULL,
    sort_order  INT          NOT NULL DEFAULT 0,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_lanemsg_lane (lane_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS moderation_findings (
    id              VARCHAR(64)  NOT NULL PRIMARY KEY,
    scene           VARCHAR(16)  NOT NULL DEFAULT 'publish',
    verdict         VARCHAR(16)  NOT NULL DEFAULT 'pass',
    rule_code       VARCHAR(64)  NOT NULL DEFAULT '',
    target          VARCHAR(255) NOT NULL DEFAULT '',
    message         VARCHAR(1024) NOT NULL DEFAULT '',
    fix_text        VARCHAR(1024) NULL,
    task_id         VARCHAR(32)  NULL,
    conversation_id VARCHAR(32)  NULL,
    content         TEXT         NULL,
    evidence        VARCHAR(512) NULL,
    confidence      DECIMAL(4,2) NULL,
    source          VARCHAR(16)  NULL,
    feedback        VARCHAR(16)  NULL,
    feedback_by     VARCHAR(32)  NULL,
    feedback_at     DATETIME     NULL,
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS moderation_snapshots (
    id          VARCHAR(64)  NOT NULL PRIMARY KEY,
    product_id  VARCHAR(32)  NOT NULL,
    captured_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    payload     JSON         NULL,
    KEY idx_snapshot_product (product_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- ---------------------------------------------------------------- 画像与推荐域

CREATE TABLE IF NOT EXISTS user_events (
    id           BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id      VARCHAR(32)  NOT NULL,
    event_type   VARCHAR(24)  NOT NULL,
    target_type  VARCHAR(16)  NOT NULL DEFAULT '',
    target_id    VARCHAR(64)  NOT NULL DEFAULT '',
    target_title VARCHAR(255) NOT NULL DEFAULT '',
    content      VARCHAR(512) NULL,
    dwell_ms     INT          NOT NULL DEFAULT 0,
    metadata     JSON         NULL,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_event_user_time (user_id, created_at),
    KEY idx_event_type (event_type)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS user_profiles (
    user_id          VARCHAR(32)  NOT NULL PRIMARY KEY,
    version          INT          NOT NULL DEFAULT 1,
    summary          VARCHAR(512) NOT NULL DEFAULT '',
    tags             JSON         NULL,
    interests        JSON         NULL,
    budget           JSON         NULL,
    hypotheses       JSON         NULL,
    reasoning_trace  JSON         NULL,
    last_active_at   DATETIME     NULL,
    last_reasoned_at DATETIME     NULL,
    trigger_source   VARCHAR(24)  NOT NULL DEFAULT 'auto',
    updated_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS user_recommendations (
    id           BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id      VARCHAR(32) NOT NULL,
    batch_id     VARCHAR(32) NOT NULL,
    product_id   VARCHAR(32) NOT NULL,
    rank_order   INT         NOT NULL DEFAULT 0,
    score        DECIMAL(6,2) NOT NULL DEFAULT 0,
    reason       VARCHAR(512) NULL,
    generated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_rec_user (user_id, generated_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS post_comments (
    id         VARCHAR(32)  NOT NULL PRIMARY KEY,
    post_id    VARCHAR(32)  NOT NULL,
    user_id    VARCHAR(32)  NOT NULL,
    body       VARCHAR(512) NOT NULL,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_comment_post (post_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS post_likes (
    id         BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
    post_id    VARCHAR(32) NOT NULL,
    user_id    VARCHAR(32) NOT NULL,
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_post_like (post_id, user_id),
    KEY idx_post_like_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- ---------------------------------------------------------------- 监控域

CREATE TABLE IF NOT EXISTS monitor_alerts (
    id          VARCHAR(64)  NOT NULL PRIMARY KEY,
    alert_type  VARCHAR(24)  NOT NULL DEFAULT 'content',
    risk_label  VARCHAR(16)  NOT NULL DEFAULT 'watch',
    target_type VARCHAR(16)  NOT NULL DEFAULT 'post',
    target_id   VARCHAR(32)  NOT NULL DEFAULT '',
    user_id     VARCHAR(32)  NULL,
    title       VARCHAR(255) NOT NULL DEFAULT '',
    summary     VARCHAR(1024) NOT NULL DEFAULT '',
    evidence    JSON         NULL,
    suggestion  VARCHAR(512) NULL,
    confidence  DECIMAL(4,2) NULL,
    status      VARCHAR(16)  NOT NULL DEFAULT 'open',
    disposition VARCHAR(16)  NULL,
    handled_by  VARCHAR(32)  NULL,
    handled_at  DATETIME     NULL,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_monitor_status (status),
    KEY idx_monitor_type (alert_type),
    KEY idx_monitor_target (target_type, target_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
