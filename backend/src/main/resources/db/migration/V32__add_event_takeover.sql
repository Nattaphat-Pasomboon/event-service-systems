-- REQ-47: Admin ดูแลงานแทนผู้จัดงานที่ถูกระงับ หนึ่งแถวต่อหนึ่งครั้งที่เริ่มดูแล ended_at เป็น null คือยังดูแลอยู่
-- ไม่โอนความเป็นเจ้าของงาน แถวนี้แค่บอกว่า Admin คนไหนมีสิทธิ์ทำแทนในงานไหน
CREATE TABLE event_takeover (
    id         CHAR(36)    NOT NULL,
    event_id   CHAR(36)    NOT NULL,
    admin_id   CHAR(36)    NOT NULL,
    started_at DATETIME(6) NOT NULL,
    ended_at   DATETIME(6) NULL,
    PRIMARY KEY (id),
    KEY idx_event_takeover_active (event_id, admin_id, ended_at),
    KEY idx_event_takeover_admin (admin_id, ended_at),
    CONSTRAINT fk_event_takeover_event FOREIGN KEY (event_id) REFERENCES event (id) ON DELETE CASCADE,
    CONSTRAINT fk_event_takeover_admin FOREIGN KEY (admin_id) REFERENCES user_account (id)
);
