-- Safety checks before dropping comment.keywords_json
-- 1) If this returns >0, run /comment/keywords/rebuildTable first.
-- select count(1) as missing_keyword_rows
-- from comment c
-- left join (select distinct comment_id from comment_keyword) ck on ck.comment_id = c.id
-- where ck.comment_id is null;

ALTER TABLE `comment` DROP COLUMN `keywords_json`;
