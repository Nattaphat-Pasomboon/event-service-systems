-- บูธที่ผู้ค้าโหมด B อยากได้ 1-3 ที่ เป็นแค่ความต้องการ ไม่ใช่การจอง จึงไม่กันบูธ
-- event_id และ zone_id เก็บซ้ำเพื่อให้ foreign key บังคับว่าบูธอยู่ในโซนเดียวกับการจอง
ALTER TABLE booking ADD UNIQUE KEY uk_booking_event_zone (id, event_id, zone_id);

CREATE TABLE booking_preferred_booth (
    id         CHAR(36)   NOT NULL,
    booking_id CHAR(36)   NOT NULL,
    event_id   CHAR(36)   NOT NULL,
    zone_id    CHAR(36)   NOT NULL,
    booth_id   CHAR(36)   NOT NULL,
    priority   TINYINT    NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_booking_preferred_booth_booth (booking_id, booth_id),
    UNIQUE KEY uk_booking_preferred_booth_priority (booking_id, priority),
    CONSTRAINT chk_booking_preferred_booth_priority CHECK (priority BETWEEN 1 AND 3),
    CONSTRAINT fk_booking_preferred_booth_booking FOREIGN KEY (booking_id, event_id, zone_id)
        REFERENCES booking (id, event_id, zone_id),
    CONSTRAINT fk_booking_preferred_booth_booth FOREIGN KEY (event_id, zone_id, booth_id)
        REFERENCES event_booth (event_id, zone_id, id)
);
