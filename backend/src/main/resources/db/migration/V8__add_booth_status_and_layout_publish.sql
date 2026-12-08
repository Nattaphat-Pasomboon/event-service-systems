-- สถานะบูธที่ผู้จัดงานกำหนดเอง สถานะถูกกันไว้/จองแล้วจะมาจากการจอง
ALTER TABLE event_booth
    ADD COLUMN status ENUM('AVAILABLE', 'DISABLED') NOT NULL DEFAULT 'AVAILABLE';

ALTER TABLE event
    ADD COLUMN layout_published_at DATETIME(6) NULL;
