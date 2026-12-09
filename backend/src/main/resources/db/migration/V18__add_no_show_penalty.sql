-- REQ-25: ผู้ค้าไม่เข้าร่วมงานและบทลงโทษ
-- 1) เวลาเปิดงาน ใช้นับ "หลังเปิดงาน 1-2 ชม." ของ job No-show (NULL = ยังไม่ตั้ง job จะข้ามงานนี้)
ALTER TABLE event ADD COLUMN open_time TIME NULL;

-- 2) สถานะการเข้าร่วมของการจองที่ชำระแล้ว NULL = ยังไม่ตัดสิน
--    ATTENDED เช็คอินแล้ว (ตรงกับ checked_in_at) NO_SHOW ไม่มา (no_show_at = เวลาที่มาร์ค) EXCUSED มีเหตุผลที่ผู้จัดงานยอมรับ ไม่นับโทษ
ALTER TABLE booking
    ADD COLUMN attendance_status ENUM('ATTENDED', 'NO_SHOW', 'EXCUSED') NULL,
    ADD COLUMN no_show_at        DATETIME(6) NULL;
-- การจองที่เช็คอินไว้ก่อนหน้า (V17) ถือว่าเข้าร่วมแล้ว
UPDATE booking SET attendance_status = 'ATTENDED' WHERE checked_in_at IS NOT NULL;
ALTER TABLE booking
    ADD CONSTRAINT chk_booking_attended CHECK ((attendance_status <=> 'ATTENDED') = (checked_in_at IS NOT NULL)),
    ADD CONSTRAINT chk_booking_no_show  CHECK ((attendance_status <=> 'NO_SHOW') = (no_show_at IS NOT NULL));

-- 3) สิทธิ์จองของผู้ค้า นับ No-show สะสมข้ามทุกผู้จัดงาน แถวเดียวต่อผู้ค้า
--    counted_since: นับเฉพาะ No-show ตั้งแต่เวลานี้ (รีเซ็ตเมื่อครบกำหนดห้ามจอง)
--    appeal_cleared: Admin อนุมัติอุทธรณ์ของ No-show ครั้งที่ 2 แล้ว
CREATE TABLE vendor_penalty (
    vendor_id      CHAR(36)    NOT NULL,
    no_show_count  INT         NOT NULL DEFAULT 0,
    status         ENUM('ACTIVE', 'APPEAL_REQUIRED', 'BANNED') NOT NULL DEFAULT 'ACTIVE',
    appeal_cleared BOOLEAN     NOT NULL DEFAULT FALSE,
    banned_until   DATETIME(6) NULL,
    counted_since  DATETIME(6) NULL,
    updated_at     DATETIME(6) NOT NULL,
    PRIMARY KEY (vendor_id),
    CONSTRAINT fk_vendor_penalty_vendor FOREIGN KEY (vendor_id) REFERENCES user_account (id),
    CONSTRAINT chk_vendor_penalty_count CHECK (no_show_count >= 0),
    CONSTRAINT chk_vendor_penalty_ban CHECK ((status = 'BANNED') = (banned_until IS NOT NULL))
);

-- 4) คำขออุทธรณ์ขอสิทธิ์จองคืน (No-show ครั้งที่ 2) ผู้ค้ามีคำขอที่รอพิจารณาได้ครั้งละหนึ่งคำขอ
CREATE TABLE booking_appeal (
    id                CHAR(36)    NOT NULL,
    vendor_id         CHAR(36)    NOT NULL,
    message           TEXT        NOT NULL,
    status            ENUM('PENDING', 'ACCEPTED', 'REJECTED') NOT NULL DEFAULT 'PENDING',
    decision_note     TEXT        NULL,
    decided_by        CHAR(36)    NULL,
    decided_at        DATETIME(6) NULL,
    created_at        DATETIME(6) NOT NULL,
    pending_vendor_id CHAR(36) GENERATED ALWAYS AS (IF(status = 'PENDING', vendor_id, NULL)) VIRTUAL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_booking_appeal_pending (pending_vendor_id),
    KEY idx_booking_appeal_status (status, created_at),
    CONSTRAINT fk_booking_appeal_vendor  FOREIGN KEY (vendor_id)  REFERENCES user_account (id),
    CONSTRAINT fk_booking_appeal_decider FOREIGN KEY (decided_by) REFERENCES user_account (id),
    CONSTRAINT chk_booking_appeal_decided CHECK (
        (status = 'PENDING' AND decided_at IS NULL AND decided_by IS NULL AND decision_note IS NULL)
        OR (status <> 'PENDING' AND decided_at IS NOT NULL AND decided_by IS NOT NULL AND decision_note IS NOT NULL))
);
