-- REQ-26: ผู้จัดงานยกเลิก Event และรายการคืนเงิน

ALTER TABLE event
    ADD COLUMN cancel_reason TEXT        NULL,
    ADD COLUMN cancelled_at  DATETIME(6) NULL;

-- ยกเลิกงานที่มีผู้ค้าเช็คอินแล้วต้องเก็บประวัติเช็คอินไว้ จึงยอมให้สถานะ CANCELLED มีเช็คอินได้
ALTER TABLE booking
    DROP CHECK chk_booking_checkin;
ALTER TABLE booking
    ADD CONSTRAINT chk_booking_checkin CHECK (
        (checked_in_at IS NULL AND checked_in_by IS NULL)
        OR (checked_in_at IS NOT NULL AND checked_in_by IS NOT NULL AND status IN ('PAID', 'CANCELLED')));

-- ผู้จัดงานโอนคืนเองนอกระบบ แล้วบันทึกว่าคืนแล้วพร้อมสลิป
-- amount รวมทุกยอดที่ต้องคืน, unverified_amount คือส่วนที่มาจากสลิปที่ยังไม่ได้ตรวจตอนยกเลิก
-- booking_id เป็น NULL ได้เฉพาะแถวเดิมที่มีแค่ id (ตารางสร้างไว้ตั้งแต่ V1 ให้ foreign key อ้าง)
ALTER TABLE refund
    ADD COLUMN booking_id        CHAR(36)                    NULL,
    ADD COLUMN amount            DECIMAL(10, 2)              NULL,
    ADD COLUMN unverified_amount DECIMAL(10, 2)              NOT NULL DEFAULT 0,
    ADD COLUMN status            ENUM ('PENDING','REFUNDED') NOT NULL DEFAULT 'PENDING',
    ADD COLUMN due_at            DATETIME(6)                 NULL,
    ADD COLUMN created_at        DATETIME(6)                 NULL,
    ADD COLUMN slip_key          VARCHAR(255)                NULL,
    ADD COLUMN note              TEXT                        NULL,
    ADD COLUMN refunded_at       DATETIME(6)                 NULL,
    ADD COLUMN refunded_by       CHAR(36)                    NULL,
    ADD UNIQUE KEY uk_refund_booking (booking_id),
    ADD KEY idx_refund_status_due (status, due_at),
    ADD CONSTRAINT fk_refund_booking FOREIGN KEY (booking_id) REFERENCES booking (id),
    ADD CONSTRAINT fk_refund_refunded_by FOREIGN KEY (refunded_by) REFERENCES user_account (id),
    ADD CONSTRAINT chk_refund_amount CHECK (
        booking_id IS NULL
        OR (amount IS NOT NULL AND amount > 0 AND unverified_amount >= 0 AND unverified_amount <= amount
            AND due_at IS NOT NULL AND created_at IS NOT NULL)),
    ADD CONSTRAINT chk_refund_done CHECK (
        (status = 'REFUNDED') = (refunded_at IS NOT NULL)
        AND (status = 'REFUNDED') = (refunded_by IS NOT NULL)
        AND (status = 'REFUNDED') = (slip_key IS NOT NULL));
