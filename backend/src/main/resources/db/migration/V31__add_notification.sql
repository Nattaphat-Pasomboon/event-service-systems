-- REQ-46: แจ้งเตือนบนเว็บ ระบบบันทึกคู่กับอีเมลทุกฉบับที่ส่งหาผู้ใช้ที่มีบัญชี
-- ลบบัญชีแล้วแจ้งเตือนของบัญชีนั้นหายตาม
CREATE TABLE notification (
    id         CHAR(36)     NOT NULL,
    user_id    CHAR(36)     NOT NULL,
    title      VARCHAR(255) NOT NULL,
    message    TEXT         NOT NULL,
    created_at DATETIME(6)  NOT NULL,
    read_at    DATETIME(6)  NULL,
    PRIMARY KEY (id),
    KEY idx_notification_user_created (user_id, created_at),
    KEY idx_notification_user_unread (user_id, read_at),
    CONSTRAINT fk_notification_user FOREIGN KEY (user_id) REFERENCES user_account (id) ON DELETE CASCADE
);
