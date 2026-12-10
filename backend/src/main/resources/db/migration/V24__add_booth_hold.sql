-- REQ-30 ล็อกบูธโหมด A ระหว่างผู้ค้ากรอกข้อมูล แถวที่หมดเวลาแล้วถือว่าไม่มี และถูกแทนเมื่อมีคนล็อกใหม่
-- 1 บูธมีผู้ล็อกได้รายเดียว และผู้ค้า 1 รายล็อกได้บูธเดียวต่อ Event
CREATE TABLE booth_hold (
    id         CHAR(36)    NOT NULL,
    event_id   CHAR(36)    NOT NULL,
    booth_id   CHAR(36)    NOT NULL,
    vendor_id  CHAR(36)    NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_booth_hold_booth (booth_id),
    UNIQUE KEY uk_booth_hold_vendor (event_id, vendor_id),
    CONSTRAINT fk_booth_hold_event  FOREIGN KEY (event_id) REFERENCES event (id),
    CONSTRAINT fk_booth_hold_booth  FOREIGN KEY (booth_id) REFERENCES event_booth (id) ON DELETE CASCADE,
    CONSTRAINT fk_booth_hold_vendor FOREIGN KEY (vendor_id) REFERENCES user_account (id)
);
