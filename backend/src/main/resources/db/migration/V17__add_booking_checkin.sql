-- REQ-24: เช็คอินผู้ค้าวันงาน
-- checkin_token_hash: SHA-256 ของรหัส QR ที่ส่งให้ผู้ค้าตอนยืนยันชำระเงิน (เก็บแค่ hash เปิดดูรหัสเดิมไม่ได้)
-- checked_in_at / checked_in_by: เวลาและผู้จัดงานที่เช็คอินให้ NULL คือยังไม่เช็คอิน
ALTER TABLE booking
    ADD COLUMN checkin_token_hash CHAR(64)    NULL,
    ADD COLUMN checked_in_at      DATETIME(6) NULL,
    ADD COLUMN checked_in_by      CHAR(36)    NULL,
    ADD UNIQUE KEY uk_booking_checkin_token (checkin_token_hash),
    ADD CONSTRAINT fk_booking_checked_in_by FOREIGN KEY (checked_in_by) REFERENCES user_account (id),
    ADD CONSTRAINT chk_booking_checkin CHECK (
        (checked_in_at IS NULL AND checked_in_by IS NULL)
        OR (checked_in_at IS NOT NULL AND checked_in_by IS NOT NULL AND status = 'PAID'));
