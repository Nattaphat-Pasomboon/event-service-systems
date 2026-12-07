-- REQ-4: รายการ Event รออนุมัติ ต้องแสดงชื่องาน ผู้จัดงาน และโหมดจอง
-- คอลัมน์เป็น NULL ได้ เพราะ Event ที่มีอยู่ก่อนหน้านี้ไม่มีค่าเหล่านี้ และ Draft อาจยังไม่ได้เลือกโหมด
ALTER TABLE event
    ADD COLUMN name         VARCHAR(150) NULL AFTER code,
    ADD COLUMN organizer_id CHAR(36)     NULL AFTER name,
    ADD COLUMN booking_mode ENUM('MODE_A','MODE_B') NULL AFTER organizer_id,
    ADD KEY idx_event_organizer (organizer_id),
    ADD CONSTRAINT fk_event_organizer FOREIGN KEY (organizer_id) REFERENCES user_account (id);
