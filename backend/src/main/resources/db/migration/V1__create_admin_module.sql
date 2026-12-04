-- Admin module (ที่มา: backend/docs/dbml/admin.dbml)

-- ตารางของโมดูล user, event, refund, payment สร้างเท่าที่ foreign key ต้องใช้
-- โมดูลเจ้าของเพิ่มคอลัมน์ใน migration ถัดไป

CREATE TABLE user_account (
    id     CHAR(36)     NOT NULL,
    email  VARCHAR(150) NOT NULL,
    role   ENUM('ADMIN','ORGANIZER','VENDOR') NOT NULL,
    status ENUM('ACTIVE','SUSPENDED','BANNED') NOT NULL DEFAULT 'ACTIVE',
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_account_email (email)
);

CREATE TABLE event (
    id     CHAR(36)    NOT NULL,
    code   VARCHAR(20) NOT NULL,
    status ENUM('DRAFT','PENDING_APPROVAL','OPEN','CLOSED','COMPLETED','CANCELLED') NOT NULL DEFAULT 'DRAFT',
    PRIMARY KEY (id),
    UNIQUE KEY uk_event_code (code)
);

CREATE TABLE refund (
    id CHAR(36) NOT NULL,
    PRIMARY KEY (id)
);

CREATE TABLE payment (
    id CHAR(36) NOT NULL,
    PRIMARY KEY (id)
);

-- Admin 1: อนุมัติคำขอเป็นผู้จัดงาน

CREATE TABLE organizer_request (
    id                 CHAR(36)     NOT NULL,
    code               VARCHAR(20)  NOT NULL,
    user_id            CHAR(36)     NOT NULL,
    contact_name       VARCHAR(100) NOT NULL,
    contact_email      VARCHAR(150) NOT NULL,
    contact_phone      VARCHAR(20)  NOT NULL,
    business_name      VARCHAR(150) NOT NULL,
    business_type      VARCHAR(80)  NOT NULL,
    business_address   TEXT         NOT NULL,
    business_detail    TEXT,
    status             ENUM('PENDING','APPROVED','REJECTED') NOT NULL DEFAULT 'PENDING',
    submitted_at       DATETIME     NOT NULL,
    review_due_at      DATETIME     NOT NULL,
    is_data_complete   BOOLEAN      NOT NULL DEFAULT FALSE,
    is_document_valid  BOOLEAN      NOT NULL DEFAULT FALSE,
    is_name_matched    BOOLEAN      NOT NULL DEFAULT FALSE,
    is_history_trusted BOOLEAN      NOT NULL DEFAULT FALSE,
    reviewed_by        CHAR(36),
    reviewed_at        DATETIME,
    reject_topic       VARCHAR(150),
    reject_detail      TEXT,
    PRIMARY KEY (id),
    UNIQUE KEY uk_organizer_request_code (code),
    KEY idx_organizer_request_status_due (status, review_due_at),
    KEY idx_organizer_request_user (user_id),
    CONSTRAINT fk_organizer_request_user     FOREIGN KEY (user_id)     REFERENCES user_account (id),
    CONSTRAINT fk_organizer_request_reviewer FOREIGN KEY (reviewed_by) REFERENCES user_account (id)
);

CREATE TABLE organizer_document (
    id                   CHAR(36)     NOT NULL,
    organizer_request_id CHAR(36)     NOT NULL,
    type                 ENUM('ID_CARD','BUSINESS_REGISTRATION','BUSINESS_PHOTO','PORTFOLIO') NOT NULL,
    file_key             VARCHAR(255) NOT NULL,
    uploaded_at          DATETIME     NOT NULL,
    PRIMARY KEY (id),
    KEY idx_organizer_document_request (organizer_request_id),
    CONSTRAINT fk_organizer_document_request FOREIGN KEY (organizer_request_id) REFERENCES organizer_request (id)
);

-- Admin 2: อนุมัติ Event

CREATE TABLE event_review (
    id            CHAR(36)     NOT NULL,
    event_id      CHAR(36)     NOT NULL,
    submitted_at  DATETIME     NOT NULL,
    review_due_at DATETIME     NOT NULL,
    result        ENUM('APPROVED','RETURNED'),
    checklist     JSON,
    fix_section   VARCHAR(100),
    reason        TEXT,
    reviewed_by   CHAR(36),
    reviewed_at   DATETIME,
    PRIMARY KEY (id),
    KEY idx_event_review_event (event_id, submitted_at),
    KEY idx_event_review_result_due (result, review_due_at),
    CONSTRAINT fk_event_review_event    FOREIGN KEY (event_id)    REFERENCES event (id),
    CONSTRAINT fk_event_review_reviewer FOREIGN KEY (reviewed_by) REFERENCES user_account (id)
);

-- Admin 3: ระงับบัญชีและอุทธรณ์

CREATE TABLE account_suspension (
    id           CHAR(36) NOT NULL,
    user_id      CHAR(36) NOT NULL,
    type         ENUM('TEMPORARY','PERMANENT') NOT NULL,
    reason       TEXT     NOT NULL,
    suspended_by CHAR(36) NOT NULL,
    suspended_at DATETIME NOT NULL,
    lifted_by    CHAR(36),
    lifted_at    DATETIME,
    PRIMARY KEY (id),
    KEY idx_account_suspension_user (user_id, lifted_at),
    CONSTRAINT fk_account_suspension_user   FOREIGN KEY (user_id)      REFERENCES user_account (id),
    CONSTRAINT fk_account_suspension_by     FOREIGN KEY (suspended_by) REFERENCES user_account (id),
    CONSTRAINT fk_account_suspension_lifter FOREIGN KEY (lifted_by)    REFERENCES user_account (id)
);

CREATE TABLE appeal (
    id            CHAR(36)    NOT NULL,
    code          VARCHAR(20) NOT NULL,
    suspension_id CHAR(36)    NOT NULL,
    message       TEXT        NOT NULL,
    file_key      VARCHAR(255),
    status        ENUM('PENDING','ACCEPTED','REJECTED') NOT NULL DEFAULT 'PENDING',
    decision_note TEXT,
    decided_by    CHAR(36),
    decided_at    DATETIME,
    created_at    DATETIME    NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_appeal_code (code),
    KEY idx_appeal_suspension (suspension_id),
    KEY idx_appeal_status (status),
    CONSTRAINT fk_appeal_suspension FOREIGN KEY (suspension_id) REFERENCES account_suspension (id),
    CONSTRAINT fk_appeal_decider    FOREIGN KEY (decided_by)    REFERENCES user_account (id)
);

-- Admin 4: ธุรกรรมที่ต้องตรวจสอบ

CREATE TABLE transaction_case (
    id              CHAR(36)      NOT NULL,
    code            VARCHAR(20)   NOT NULL,
    type            ENUM('REFUND_OVERDUE','PAYMENT_DISPUTE') NOT NULL,
    status          ENUM('OPEN','RESOLVED','MONITORING','ESCALATED') NOT NULL DEFAULT 'OPEN',
    organizer_id    CHAR(36)      NOT NULL,
    vendor_id       CHAR(36)      NOT NULL,
    refund_id       CHAR(36),
    payment_id      CHAR(36),
    amount          DECIMAL(10,2) NOT NULL,
    refund_due_at   DATETIME,
    evidence_key    VARCHAR(255),
    resolution_note TEXT,
    suspension_id   CHAR(36),
    closed_by       CHAR(36),
    closed_at       DATETIME,
    created_at      DATETIME      NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_transaction_case_code (code),
    KEY idx_transaction_case_status_type (status, type),
    KEY idx_transaction_case_organizer (organizer_id),
    CONSTRAINT fk_transaction_case_organizer  FOREIGN KEY (organizer_id)  REFERENCES user_account (id),
    CONSTRAINT fk_transaction_case_vendor     FOREIGN KEY (vendor_id)     REFERENCES user_account (id),
    CONSTRAINT fk_transaction_case_refund     FOREIGN KEY (refund_id)     REFERENCES refund (id),
    CONSTRAINT fk_transaction_case_payment    FOREIGN KEY (payment_id)    REFERENCES payment (id),
    CONSTRAINT fk_transaction_case_suspension FOREIGN KEY (suspension_id) REFERENCES account_suspension (id),
    CONSTRAINT fk_transaction_case_closer     FOREIGN KEY (closed_by)     REFERENCES user_account (id)
);

CREATE TABLE transaction_case_note (
    id         CHAR(36) NOT NULL,
    case_id    CHAR(36) NOT NULL,
    author_id  CHAR(36),
    detail     TEXT     NOT NULL,
    created_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    KEY idx_transaction_case_note_case (case_id, created_at),
    CONSTRAINT fk_transaction_case_note_case   FOREIGN KEY (case_id)   REFERENCES transaction_case (id),
    CONSTRAINT fk_transaction_case_note_author FOREIGN KEY (author_id) REFERENCES user_account (id)
);

-- Admin 5: Audit Log

CREATE TABLE audit_log (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    actor_id    CHAR(36)    NOT NULL,
    action      VARCHAR(50) NOT NULL,
    target_type VARCHAR(50) NOT NULL,
    target_id   CHAR(36)    NOT NULL,
    target_code VARCHAR(30),
    detail      TEXT,
    created_at  DATETIME    NOT NULL,
    PRIMARY KEY (id),
    KEY idx_audit_log_created (created_at),
    KEY idx_audit_log_target (target_type, target_id),
    KEY idx_audit_log_actor (actor_id),
    CONSTRAINT fk_audit_log_actor FOREIGN KEY (actor_id) REFERENCES user_account (id)
);
