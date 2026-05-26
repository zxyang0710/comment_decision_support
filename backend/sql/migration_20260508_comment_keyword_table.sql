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
