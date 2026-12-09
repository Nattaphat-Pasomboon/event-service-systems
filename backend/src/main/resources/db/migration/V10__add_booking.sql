-- คำขอเช่าบูธของผู้ค้า โหมด A ระบุบูธตั้งแต่ส่งคำขอ โหมด B ระบุแค่โซนจนกว่าจะจัดสรร
-- สถานะบูธและโควตาโซนคิดจากการจองที่ยังเปิดอยู่ ไม่ได้เก็บซ้ำที่บูธหรือโซน
ALTER TABLE event_booth ADD UNIQUE KEY uk_event_booth_event_id (event_id, id);

CREATE TABLE booking (
    id               CHAR(36)     NOT NULL,
    event_id         CHAR(36)     NOT NULL,
    vendor_id        CHAR(36)     NOT NULL,
    zone_id          CHAR(36)     NOT NULL,
    booth_id         CHAR(36)     NULL,
    product_category VARCHAR(100) NOT NULL,
    product_detail   TEXT         NULL,
    status           ENUM('PENDING_APPROVAL', 'AWAITING_PAYMENT', 'REJECTED', 'CANCELLED')
                     NOT NULL DEFAULT 'PENDING_APPROVAL',
    submitted_at     DATETIME(6)  NOT NULL,
    reminded_at      DATETIME(6)  NULL,
    decided_at       DATETIME(6)  NULL,
    reason           VARCHAR(500) NULL,
    PRIMARY KEY (id),
    KEY idx_booking_event (event_id, submitted_at),
    KEY idx_booking_status (status, submitted_at),
    CONSTRAINT fk_booking_event  FOREIGN KEY (event_id) REFERENCES event (id),
    CONSTRAINT fk_booking_vendor FOREIGN KEY (vendor_id) REFERENCES user_account (id),
    CONSTRAINT fk_booking_zone   FOREIGN KEY (event_id, zone_id) REFERENCES event_zone (event_id, id),
    CONSTRAINT fk_booking_booth  FOREIGN KEY (event_id, booth_id) REFERENCES event_booth (event_id, id)
);
