package com.linnea.tradingagent.config;

import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 轻量数据库迁移：保证已有数据库也能获得图片相关字段。
 * 新库由 schema.sql 直接创建完整结构。
 */
@Component
@Order(0)
public class DatabaseMigration implements CommandLineRunner {

    private final JdbcTemplate jdbcTemplate;

    public DatabaseMigration(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(String... args) {
        addColumnIfMissing("users", "avatar_url", "VARCHAR(512) NULL");
        addColumnIfMissing("users", "avatar_key", "VARCHAR(512) NULL");
        addColumnIfMissing("conversations", "peer_unread", "INT NOT NULL DEFAULT 0");
        addColumnIfMissing("agent_tasks", "suggest_wanted", "TINYINT(1) NOT NULL DEFAULT 0");
        addColumnIfMissing("agent_tasks", "wanted_draft", "JSON NULL");
        addColumnIfMissing("users", "role", "VARCHAR(16) NOT NULL DEFAULT 'user'");
        addColumnIfMissing("posts", "media", "JSON NULL");
        addColumnIfMissing("posts", "monitor_status", "VARCHAR(16) NOT NULL DEFAULT 'normal'");
        addColumnIfMissing("posts", "monitor_note", "VARCHAR(255) NULL");
        addColumnIfMissing("banners", "image_url", "VARCHAR(512) NULL");
        addColumnIfMissing("moderation_findings", "content", "TEXT NULL");
        addColumnIfMissing("moderation_findings", "evidence", "VARCHAR(512) NULL");
        addColumnIfMissing("moderation_findings", "confidence", "DECIMAL(4,2) NULL");
        addColumnIfMissing("moderation_findings", "source", "VARCHAR(16) NULL");
        addColumnIfMissing("moderation_findings", "feedback", "VARCHAR(16) NULL");
        addColumnIfMissing("moderation_findings", "feedback_by", "VARCHAR(32) NULL");
        addColumnIfMissing("moderation_findings", "feedback_at", "DATETIME NULL");
    }

    private void addColumnIfMissing(String table, String column, String definition) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns "
                        + "WHERE table_schema = DATABASE() AND table_name = ? AND column_name = ?",
                Integer.class, table, column);
        if (count != null && count == 0) {
            jdbcTemplate.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
        }
    }
}
