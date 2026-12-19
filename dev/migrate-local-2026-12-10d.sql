-- Local dev database only (2026-12-10): a line's "Part produced" may be a still picture (PNG / JPEG)
-- instead of a video, and sublines may have one too (owner). Videos already uploaded stay video/mp4.
-- Back up first (H2 BACKUP TO), then run with org.h2.tools.RunScript (MODE=Oracle in the URL).

ALTER TABLE line_part_video ADD COLUMN IF NOT EXISTS content_type VARCHAR2(20 CHAR) DEFAULT 'video/mp4' NOT NULL;
ALTER TABLE line_part_video ADD CONSTRAINT IF NOT EXISTS ck_part_video_type
    CHECK (content_type IN ('video/mp4','image/png','image/jpeg'));
