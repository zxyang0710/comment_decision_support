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
