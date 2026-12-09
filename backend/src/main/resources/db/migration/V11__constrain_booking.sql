-- REQ-20 (review): กันข้อมูลการจองผิดที่ระดับ DB
-- 1) บูธของการจองต้องอยู่ในโซนเดียวกับการจอง (booth_id เป็น NULL ได้ จึงไม่ถูกบังคับ)
ALTER TABLE event_booth ADD UNIQUE KEY uk_event_booth_zone_id (event_id, zone_id, id);
ALTER TABLE booking DROP FOREIGN KEY fk_booking_booth;
ALTER TABLE booking
    ADD CONSTRAINT fk_booking_booth_zone FOREIGN KEY (event_id, zone_id, booth_id)
        REFERENCES event_booth (event_id, zone_id, id);
ALTER TABLE event_booth DROP KEY uk_event_booth_event_id;

-- 2) 1 บูธมีการจองที่ยังเปิดอยู่ได้รายการเดียว และ 1 ผู้ค้ามีได้ 1 รายการต่อ Event
-- คอลัมน์เป็น NULL เมื่อถูกปฏิเสธหรือยกเลิก unique key จึงไม่นับ และจองใหม่ได้
ALTER TABLE booking
    ADD COLUMN open_booth_id CHAR(36)
        GENERATED ALWAYS AS (IF(status IN ('PENDING_APPROVAL', 'AWAITING_PAYMENT'), booth_id, NULL)) VIRTUAL,
    ADD COLUMN open_vendor_id CHAR(36)
        GENERATED ALWAYS AS (IF(status IN ('PENDING_APPROVAL', 'AWAITING_PAYMENT'), vendor_id, NULL)) VIRTUAL,
    ADD UNIQUE KEY uk_booking_open_booth (open_booth_id),
    ADD UNIQUE KEY uk_booking_open_vendor (event_id, open_vendor_id);
