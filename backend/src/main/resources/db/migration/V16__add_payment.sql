-- REQ-23: การชำระเงินด้วยสลิป ผู้ค้าส่งสลิปได้ไม่เกิน 3 ครั้งต่อใบแจ้งหนี้ ผู้จัดงานตรวจแล้วยืนยันหรือปฏิเสธ

-- 1) การจองที่ชำระเงินแล้วยังถือบูธและสิทธิ์จองของผู้ค้าไว้ จึงต้องนับ PAID เป็นการจองที่เปิดอยู่ด้วย
--    ต้องถอด unique key และคอลัมน์คำนวณก่อน เพราะแก้ ENUM ของคอลัมน์ที่คอลัมน์พวกนี้อ้างอยู่ไม่ได้
ALTER TABLE booking
    DROP INDEX uk_booking_open_booth,
    DROP INDEX uk_booking_open_vendor;
ALTER TABLE booking
    DROP COLUMN open_booth_id,
    DROP COLUMN open_vendor_id;
ALTER TABLE booking
    MODIFY COLUMN status ENUM('PENDING_APPROVAL', 'AWAITING_PAYMENT', 'PAID', 'REJECTED', 'CANCELLED')
        NOT NULL DEFAULT 'PENDING_APPROVAL';
ALTER TABLE booking
    ADD COLUMN open_booth_id CHAR(36)
        GENERATED ALWAYS AS (IF(status IN ('PENDING_APPROVAL', 'AWAITING_PAYMENT', 'PAID'), booth_id, NULL)) VIRTUAL,
    ADD COLUMN open_vendor_id CHAR(36)
        GENERATED ALWAYS AS (IF(status IN ('PENDING_APPROVAL', 'AWAITING_PAYMENT', 'PAID'), vendor_id, NULL)) VIRTUAL,
    ADD UNIQUE KEY uk_booking_open_booth (open_booth_id),
    ADD UNIQUE KEY uk_booking_open_vendor (event_id, open_vendor_id);

-- 2) ตาราง payment ที่ V1 สร้างไว้เป็นแค่ id (ยังไม่มีแถว) เติมคอลัมน์ที่ต้องใช้
--    amount: ยอดที่ผู้ค้าระบุว่าโอน  verified_amount: ยอดที่ผู้จัดงานตรวจแล้วรับรอง (ปฏิเสธเพราะยอดขาดก็รับรองส่วนที่ได้รับจริงได้)
--    ยอดที่ชำระแล้วของใบแจ้งหนี้ = ผลรวม verified_amount
--    attempt_no: ครั้งที่ส่ง 1-3  สลิปที่ยังรอตรวจมีได้ใบเดียวต่อใบแจ้งหนี้ (pending_invoice_id เป็น NULL เมื่อตรวจแล้ว)
ALTER TABLE payment
    ADD COLUMN invoice_id      CHAR(36)      NOT NULL,
    ADD COLUMN attempt_no      TINYINT       NOT NULL,
    ADD COLUMN amount          DECIMAL(10,2) NOT NULL,
    ADD COLUMN verified_amount DECIMAL(10,2) NULL,
    ADD COLUMN slip_key        VARCHAR(255)  NOT NULL,
    ADD COLUMN status          ENUM('PENDING', 'CONFIRMED', 'REJECTED') NOT NULL DEFAULT 'PENDING',
    ADD COLUMN submitted_at    DATETIME(6)   NOT NULL,
    ADD COLUMN reviewed_at     DATETIME(6)   NULL,
    ADD COLUMN reviewed_by     CHAR(36)      NULL,
    ADD COLUMN reject_reason   VARCHAR(500)  NULL,
    ADD COLUMN pending_invoice_id CHAR(36)
        GENERATED ALWAYS AS (IF(status = 'PENDING', invoice_id, NULL)) VIRTUAL,
    ADD UNIQUE KEY uk_payment_invoice_attempt (invoice_id, attempt_no),
    ADD UNIQUE KEY uk_payment_pending_invoice (pending_invoice_id),
    ADD KEY idx_payment_status (status, submitted_at),
    ADD CONSTRAINT fk_payment_invoice  FOREIGN KEY (invoice_id)  REFERENCES invoice (id),
    ADD CONSTRAINT fk_payment_reviewer FOREIGN KEY (reviewed_by) REFERENCES user_account (id),
    ADD CONSTRAINT chk_payment_attempt CHECK (attempt_no BETWEEN 1 AND 3),
    ADD CONSTRAINT chk_payment_amount  CHECK (amount > 0),
    ADD CONSTRAINT chk_payment_verified CHECK (verified_amount IS NULL OR (verified_amount >= 0 AND verified_amount <= amount)),
    ADD CONSTRAINT chk_payment_review CHECK (
        (status = 'PENDING' AND reviewed_at IS NULL AND verified_amount IS NULL)
        OR (status <> 'PENDING' AND reviewed_at IS NOT NULL AND reviewed_by IS NOT NULL AND verified_amount IS NOT NULL)),
    ADD CONSTRAINT chk_payment_reject CHECK (status <> 'REJECTED' OR reject_reason IS NOT NULL);
