-- REQ-35: คำอุทธรณ์แนบหลักฐานได้หลายไฟล์ (สูงสุด 3 ไฟล์ ตรวจใน service)
-- appeal.file_key เดิมเก็บได้ไฟล์เดียว คงไว้สำหรับคำอุทธรณ์เก่า ไฟล์ใหม่เก็บในตารางนี้
CREATE TABLE appeal_attachment (
    id          CHAR(36)     NOT NULL,
    appeal_id   CHAR(36)     NOT NULL,
    file_key    VARCHAR(255) NOT NULL,
    uploaded_at DATETIME     NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_appeal_attachment_key (file_key),
    KEY idx_appeal_attachment_appeal (appeal_id),
    CONSTRAINT fk_appeal_attachment_appeal FOREIGN KEY (appeal_id) REFERENCES appeal (id)
);
