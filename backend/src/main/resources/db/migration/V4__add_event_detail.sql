-- REQ-5: ตรวจ Event ต้องดูวันจัดงาน สถานที่ ผังบูธ ราคาแต่ละโซน และเงื่อนไขการยกเลิก
-- คอลัมน์ของ event เป็น NULL ได้ เพราะ Draft อาจยังกรอกไม่ครบ และ Event ที่มีอยู่ก่อนหน้านี้ไม่มีค่าเหล่านี้
ALTER TABLE event
    ADD COLUMN description TEXT         NULL AFTER booking_mode,
    ADD COLUMN location    VARCHAR(255) NULL AFTER description,
    ADD COLUMN start_date  DATE         NULL AFTER location,
    ADD COLUMN end_date    DATE         NULL AFTER start_date;

-- โซนสำหรับจัดกลุ่มบูธ ราคาเป็นค่าเช่าต่อบูธในโซนนั้น
CREATE TABLE event_zone (
    id       CHAR(36)      NOT NULL,
    event_id CHAR(36)      NOT NULL,
    name     VARCHAR(50)   NOT NULL,
    price    DECIMAL(10,2) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_event_zone_name (event_id, name),
    CONSTRAINT fk_event_zone_event FOREIGN KEY (event_id) REFERENCES event (id)
);

-- บูธในผัง ขนาดเป็นเมตร pos_x/pos_y เป็นตำแหน่งบนผัง (NULL ได้ ถ้าผู้จัดงานกรอกเป็นรายการ)
CREATE TABLE event_booth (
    id       CHAR(36)     NOT NULL,
    event_id CHAR(36)     NOT NULL,
    zone_id  CHAR(36)     NULL,
    code     VARCHAR(10)  NOT NULL,
    width_m  DECIMAL(5,2) NOT NULL,
    depth_m  DECIMAL(5,2) NOT NULL,
    pos_x    INT          NULL,
    pos_y    INT          NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_event_booth_code (event_id, code),
    KEY idx_event_booth_zone (zone_id),
    CONSTRAINT fk_event_booth_event FOREIGN KEY (event_id) REFERENCES event (id),
    CONSTRAINT fk_event_booth_zone FOREIGN KEY (zone_id) REFERENCES event_zone (id)
);

-- เงื่อนไขยกเลิก: ยกเลิกก่อนวันจัดงานอย่างน้อย days_before วัน คืนเงิน refund_percent %
CREATE TABLE event_cancellation_rule (
    id             CHAR(36) NOT NULL,
    event_id       CHAR(36) NOT NULL,
    days_before    INT      NOT NULL,
    refund_percent INT      NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_event_cancel_days (event_id, days_before),
    CONSTRAINT fk_event_cancel_event FOREIGN KEY (event_id) REFERENCES event (id)
);
