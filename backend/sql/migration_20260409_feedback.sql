-- 2026-04-09 feedback feature migration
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
