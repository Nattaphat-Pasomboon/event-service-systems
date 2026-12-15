-- REQ-40: สถานะ "หมดอายุ" ของการจอง = เลยกำหนดชำระเงินและไม่มีสลิปรอตรวจ (REQ.md 4.2)
-- เดิมบันทึกเป็น CANCELLED พร้อมเหตุผล "เลยกำหนดชำระเงิน"
-- EXPIRED ไม่นับเป็นการจองที่เปิดอยู่ บูธและสิทธิ์จองของผู้ค้าจึงว่างเหมือน CANCELLED
-- ต้องถอด unique key และคอลัมน์คำนวณก่อน เพราะแก้ ENUM ของคอลัมน์ที่คอลัมน์พวกนี้อ้างอยู่ไม่ได้ (เหมือน V16)
ALTER TABLE booking
    DROP INDEX uk_booking_open_booth,
    DROP INDEX uk_booking_open_vendor;
ALTER TABLE booking
    DROP COLUMN open_booth_id,
    DROP COLUMN open_vendor_id;
ALTER TABLE booking
    MODIFY COLUMN status ENUM('PENDING_APPROVAL', 'AWAITING_PAYMENT', 'PAID', 'REJECTED', 'CANCELLED', 'EXPIRED')
        NOT NULL DEFAULT 'PENDING_APPROVAL';
ALTER TABLE booking
    ADD COLUMN open_booth_id CHAR(36)
        GENERATED ALWAYS AS (IF(status IN ('PENDING_APPROVAL', 'AWAITING_PAYMENT', 'PAID'), booth_id, NULL)) VIRTUAL,
    ADD COLUMN open_vendor_id CHAR(36)
        GENERATED ALWAYS AS (IF(status IN ('PENDING_APPROVAL', 'AWAITING_PAYMENT', 'PAID'), vendor_id, NULL)) VIRTUAL,
    ADD UNIQUE KEY uk_booking_open_booth (open_booth_id),
    ADD UNIQUE KEY uk_booking_open_vendor (event_id, open_vendor_id);

UPDATE booking SET status = 'EXPIRED' WHERE status = 'CANCELLED' AND reason = 'เลยกำหนดชำระเงิน';
