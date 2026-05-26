CREATE DATABASE IF NOT EXISTS `comment_decision_support`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE `comment_decision_support`;

CREATE TABLE IF NOT EXISTS `user` (
  `id` INT NOT NULL AUTO_INCREMENT,
  `username` VARCHAR(64) NOT NULL,
  `password` VARCHAR(255) NOT NULL,
  `avatar` VARCHAR(512) DEFAULT NULL,
  `gender` VARCHAR(16) DEFAULT NULL,
  `register_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `dept` (
  `id` INT NOT NULL AUTO_INCREMENT,
  `name` VARCHAR(100) NOT NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_dept_name` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `comment` (
  `id` INT NOT NULL AUTO_INCREMENT,
  `user_id` INT NOT NULL,
  `content` TEXT NOT NULL,
  `emotion_label` INT DEFAULT NULL,
  `product_label` INT DEFAULT NULL,
  `service_label` INT DEFAULT NULL,
  `like_count` INT NOT NULL DEFAULT 0,
  `publish_time` DATE DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_comment_user_id` (`user_id`),
  KEY `idx_comment_publish_time` (`publish_time`),
  KEY `idx_comment_emotion_label` (`emotion_label`),
  KEY `idx_comment_product_label` (`product_label`),
  KEY `idx_comment_service_label` (`service_label`),
  CONSTRAINT `fk_comment_user_id`
    FOREIGN KEY (`user_id`) REFERENCES `user` (`id`)
    ON DELETE CASCADE
    ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `comment_keyword` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `comment_id` BIGINT NOT NULL,
  `keyword_text` VARCHAR(200) NOT NULL,
  `keyword_type` VARCHAR(20) NOT NULL,
  `start_offset` INT NOT NULL,
  `end_offset` INT NOT NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_ck_comment_id` (`comment_id`),
  KEY `idx_ck_type_text` (`keyword_type`, `keyword_text`),
  CONSTRAINT `fk_ck_comment_id`
    FOREIGN KEY (`comment_id`) REFERENCES `comment` (`id`)
    ON DELETE CASCADE
    ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `comment_feedback` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `comment_id` INT NOT NULL,
  `user_id` INT NOT NULL,
  `emotion_label` INT DEFAULT NULL,
  `product_label` INT DEFAULT NULL,
  `service_label` INT DEFAULT NULL,
  `keywords_json` TEXT DEFAULT NULL,
  `reason` VARCHAR(500) DEFAULT NULL,
  `status` VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  `batch_id` VARCHAR(80) DEFAULT NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `learned_time` DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_feedback_user_status` (`user_id`, `status`),
  KEY `idx_feedback_comment_id` (`comment_id`),
  CONSTRAINT `fk_feedback_comment_id`
    FOREIGN KEY (`comment_id`) REFERENCES `comment` (`id`)
    ON DELETE CASCADE
    ON UPDATE CASCADE,
  CONSTRAINT `fk_feedback_user_id`
    FOREIGN KEY (`user_id`) REFERENCES `user` (`id`)
    ON DELETE CASCADE
    ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `comment_advice_cache` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` INT NOT NULL,
  `top_k` INT NOT NULL,
  `advice_json` LONGTEXT NOT NULL,
  `model_name` VARCHAR(100) DEFAULT NULL,
  `suggestion_source` VARCHAR(32) DEFAULT NULL,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_advice_cache_user_topk` (`user_id`, `top_k`),
  KEY `idx_advice_cache_updated_at` (`updated_at`),
  CONSTRAINT `fk_advice_cache_user_id`
    FOREIGN KEY (`user_id`) REFERENCES `user` (`id`)
    ON DELETE CASCADE
    ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `model_refresh_task` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` INT DEFAULT NULL,
  `batch_id` VARCHAR(80) DEFAULT NULL,
  `trigger_source` VARCHAR(32) NOT NULL DEFAULT 'feedback',
  `refresh_mode` VARCHAR(20) NOT NULL,
  `status` VARCHAR(20) NOT NULL,
  `total_comments` INT NOT NULL DEFAULT 0,
  `success_count` INT NOT NULL DEFAULT 0,
  `fail_reason` VARCHAR(500) DEFAULT NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `start_time` DATETIME DEFAULT NULL,
  `finish_time` DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_refresh_task_user_status` (`user_id`, `status`),
  KEY `idx_refresh_task_user_finish_time` (`user_id`, `finish_time`),
  CONSTRAINT `fk_refresh_task_user_id`
    FOREIGN KEY (`user_id`) REFERENCES `user` (`id`)
    ON DELETE CASCADE
    ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
