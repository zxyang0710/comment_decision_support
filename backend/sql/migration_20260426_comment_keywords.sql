-- 2026-04-26 comment keywords persistence migration
SET @ddl = (
  SELECT IF(
    EXISTS (
      SELECT 1
      FROM information_schema.COLUMNS
      WHERE TABLE_SCHEMA = DATABASE()
        AND TABLE_NAME = 'comment'
        AND COLUMN_NAME = 'keywords_json'
    ),
    'SELECT 1',
    'ALTER TABLE `comment` ADD COLUMN `keywords_json` TEXT DEFAULT NULL AFTER `service_label`'
  )
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
