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

ALTER TABLE `model_refresh_task`
  MODIFY COLUMN `user_id` INT DEFAULT NULL;
