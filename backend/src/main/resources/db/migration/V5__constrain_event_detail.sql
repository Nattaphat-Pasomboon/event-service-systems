-- REQ-5 (review): กันข้อมูลผิดที่ระดับ DB
-- 1) เงื่อนไขยกเลิก: คืนเงิน 0-100% และจำนวนวันไม่ติดลบ
ALTER TABLE event_cancellation_rule
    ADD CONSTRAINT chk_event_cancel_percent CHECK (refund_percent BETWEEN 0 AND 100),
    ADD CONSTRAINT chk_event_cancel_days CHECK (days_before >= 0);

-- 2) บูธต้องอยู่ในโซนของ Event เดียวกัน (zone_id เป็น NULL ได้ จึงไม่ถูกบังคับ)
-- MySQL ไม่ให้ DROP แล้ว ADD FK ชื่อเดิมใน ALTER เดียวกัน จึงแยกเป็นสองคำสั่ง
ALTER TABLE event_zone ADD UNIQUE KEY uk_event_zone_event_id (event_id, id);
ALTER TABLE event_booth DROP FOREIGN KEY fk_event_booth_zone;
ALTER TABLE event_booth
    ADD CONSTRAINT fk_event_booth_zone FOREIGN KEY (event_id, zone_id) REFERENCES event_zone (event_id, id);
