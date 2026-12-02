-- Booth Event Management System v3 — MySQL 8 schema
-- แปลงจาก DBML (PostgreSQL): uuid -> CHAR(36), timestamptz -> DATETIME(6) (เก็บเป็น UTC), jsonb -> JSON

-- ==========================================
-- 1. PLATFORM CONFIGS & USERS
-- ==========================================

CREATE TABLE platform_configs (
    `key`        VARCHAR(50)  NOT NULL,
    `value`      VARCHAR(100) NOT NULL,
    description  TEXT,
    updated_at   DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (`key`)
);

INSERT INTO platform_configs (`key`, `value`, description)
VALUES ('default_commission_rate', '3.50', 'ค่าธรรมเนียมแพลตฟอร์ม (%) 3-5%');

CREATE TABLE users (
    id            CHAR(36)     NOT NULL DEFAULT (UUID()),
    email         VARCHAR(150) NOT NULL,
    password_hash TEXT         NOT NULL,
    display_name  VARCHAR(100) NOT NULL,
    phone         VARCHAR(20),
    role          ENUM('ADMIN','ORGANIZER','VENDOR','FINANCE') NOT NULL,
    is_active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_email (email)
);

CREATE TABLE vendor_profiles (
    id               CHAR(36)     NOT NULL DEFAULT (UUID()),
    user_id          CHAR(36)     NOT NULL,
    shop_name        VARCHAR(150) NOT NULL,
    category         VARCHAR(80)  NOT NULL,
    menu_description TEXT,
    tax_or_reg_no    VARCHAR(50),
    contact_phone    VARCHAR(20)  NOT NULL,
    created_at       DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at       DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_vendor_profiles_user (user_id),
    KEY idx_vendor_profiles_category (category),
    CONSTRAINT fk_vendor_profiles_user FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE TABLE vendor_documents (
    id          CHAR(36)    NOT NULL DEFAULT (UUID()),
    vendor_id   CHAR(36)    NOT NULL,
    doc_type    VARCHAR(50) NOT NULL,
    file_url    TEXT        NOT NULL,
    uploaded_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_vendor_documents_vendor (vendor_id),
    CONSTRAINT fk_vendor_documents_vendor FOREIGN KEY (vendor_id) REFERENCES vendor_profiles (id)
);

-- ==========================================
-- 2. EVENTS, ZONES, BOOTHS & ADD-ONS
-- ==========================================

CREATE TABLE events (
    id                      CHAR(36)     NOT NULL DEFAULT (UUID()),
    organizer_id            CHAR(36)     NOT NULL,
    slug                    VARCHAR(120) NOT NULL,
    title                   VARCHAR(200) NOT NULL,
    description             TEXT,
    location                VARCHAR(255) NOT NULL,
    start_date              DATE         NOT NULL,
    end_date                DATE         NOT NULL,

    application_start_at    DATETIME(6)  NOT NULL,
    application_end_at      DATETIME(6)  NOT NULL,
    required_documents_note TEXT,
    max_booths_per_vendor   SMALLINT     NOT NULL DEFAULT 1,

    deposit_percent         SMALLINT     NOT NULL DEFAULT 50,
    balance_due_at          DATETIME(6),
    refund_policy_preset    ENUM('FLEXIBLE','STANDARD','NO_REFUND') NOT NULL DEFAULT 'STANDARD',
    commission_rate         DECIMAL(5,2) NOT NULL,

    status                  ENUM('DRAFT','PENDING_APPROVAL','REJECTED','APPROVED',
                                 'OPEN_FOR_APPLICATION','CLOSED','CANCELLED') NOT NULL DEFAULT 'DRAFT',
    reviewed_by             CHAR(36),
    reviewed_at             DATETIME(6),
    reject_reason           TEXT,
    published_at            DATETIME(6),
    closed_at               DATETIME(6),
    cancelled_at            DATETIME(6),

    created_at              DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at              DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_events_slug (slug),
    KEY idx_events_status (status),
    KEY idx_events_dates (start_date, end_date),
    CONSTRAINT fk_events_organizer FOREIGN KEY (organizer_id) REFERENCES users (id),
    CONSTRAINT fk_events_reviewer  FOREIGN KEY (reviewed_by)  REFERENCES users (id)
);

CREATE TABLE event_category_quotas (
    id          CHAR(36)    NOT NULL DEFAULT (UUID()),
    event_id    CHAR(36)    NOT NULL,
    category    VARCHAR(80) NOT NULL,
    quota_limit SMALLINT    NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_event_category (event_id, category),
    CONSTRAINT fk_quota_event FOREIGN KEY (event_id) REFERENCES events (id)
);

CREATE TABLE zones (
    id          CHAR(36)     NOT NULL DEFAULT (UUID()),
    event_id    CHAR(36)     NOT NULL,
    name        VARCHAR(100) NOT NULL,
    description TEXT,
    sort_order  SMALLINT     NOT NULL DEFAULT 0,
    created_at  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_zones_event (event_id),
    CONSTRAINT fk_zones_event FOREIGN KEY (event_id) REFERENCES events (id)
);

CREATE TABLE booths (
    id         CHAR(36)      NOT NULL DEFAULT (UUID()),
    event_id   CHAR(36)      NOT NULL,
    zone_id    CHAR(36)      NOT NULL,
    code       VARCHAR(30)   NOT NULL,
    size       VARCHAR(50)   NOT NULL,
    price      DECIMAL(10,2) NOT NULL,
    status     ENUM('AVAILABLE','RESERVED','CONFIRMED','OCCUPIED','CLOSED') NOT NULL DEFAULT 'AVAILABLE',
    created_at DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_booths_event_code (event_id, code),
    KEY idx_booths_event_status (event_id, status),
    CONSTRAINT fk_booths_event FOREIGN KEY (event_id) REFERENCES events (id),
    CONSTRAINT fk_booths_zone  FOREIGN KEY (zone_id)  REFERENCES zones (id)
);

CREATE TABLE event_addons (
    id          CHAR(36)      NOT NULL DEFAULT (UUID()),
    event_id    CHAR(36)      NOT NULL,
    name        VARCHAR(120)  NOT NULL,
    description TEXT,
    price       DECIMAL(10,2) NOT NULL DEFAULT 0,
    total_stock INT           NOT NULL,
    is_active   BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at  DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_event_addons_event (event_id),
    CONSTRAINT fk_addons_event FOREIGN KEY (event_id) REFERENCES events (id)
);

-- ==========================================
-- 3. APPLICATIONS & ADD-ON SNAPSHOTS
-- ==========================================

CREATE TABLE applications (
    id                      CHAR(36)      NOT NULL DEFAULT (UUID()),
    application_no          VARCHAR(30)   NOT NULL,
    event_id                CHAR(36)      NOT NULL,
    vendor_id               CHAR(36)      NOT NULL,
    preferred_zone_id       CHAR(36)      NOT NULL,
    assigned_booth_id       CHAR(36),
    status                  ENUM('DRAFT','SUBMITTED','UNDER_REVIEW','APPROVED_PENDING_DEPOSIT','WAITLISTED',
                                 'REJECTED','DEPOSIT_PAID','FULLY_PAID','DEPOSIT_EXPIRED','BALANCE_EXPIRED',
                                 'CANCELLED','REFUNDED','CANCELLED_NO_REFUND') NOT NULL DEFAULT 'DRAFT',
    note_from_vendor        TEXT,

    booth_price_snapshot    DECIMAL(10,2) NOT NULL,
    addons_total_snapshot   DECIMAL(10,2) NOT NULL DEFAULT 0,
    total_amount_snapshot   DECIMAL(10,2) NOT NULL,
    payment_mode            ENUM('FULL_100','DEPOSIT_AND_BALANCE') NOT NULL,
    deposit_percent_applied SMALLINT      NOT NULL,
    deposit_amount          DECIMAL(10,2) NOT NULL,
    balance_amount          DECIMAL(10,2) NOT NULL DEFAULT 0,
    deposit_deadline_at     DATETIME(6),

    submitted_at            DATETIME(6),
    reviewed_by             CHAR(36),
    reviewed_at             DATETIME(6),
    reject_reason           TEXT,

    checkin_qr_token        VARCHAR(64),

    cancelled_at            DATETIME(6),
    cancel_reason           TEXT,
    locked_refund_percent   SMALLINT,
    locked_refund_amount    DECIMAL(10,2),
    refund_approved_by      CHAR(36),
    refund_approved_at      DATETIME(6),

    created_at              DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at              DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_applications_no (application_no),
    UNIQUE KEY uk_applications_qr (checkin_qr_token),
    KEY idx_applications_event_vendor (event_id, vendor_id),
    KEY idx_applications_event_status (event_id, status),
    KEY idx_applications_booth (assigned_booth_id),
    CONSTRAINT fk_app_event    FOREIGN KEY (event_id)           REFERENCES events (id),
    CONSTRAINT fk_app_vendor   FOREIGN KEY (vendor_id)          REFERENCES vendor_profiles (id),
    CONSTRAINT fk_app_zone     FOREIGN KEY (preferred_zone_id)  REFERENCES zones (id),
    CONSTRAINT fk_app_booth    FOREIGN KEY (assigned_booth_id)  REFERENCES booths (id),
    CONSTRAINT fk_app_reviewer FOREIGN KEY (reviewed_by)        REFERENCES users (id),
    CONSTRAINT fk_app_refund   FOREIGN KEY (refund_approved_by) REFERENCES users (id)
);

CREATE TABLE application_addons (
    id                  CHAR(36)      NOT NULL DEFAULT (UUID()),
    application_id      CHAR(36)      NOT NULL,
    addon_id            CHAR(36)      NOT NULL,
    quantity            SMALLINT      NOT NULL DEFAULT 1,
    unit_price_snapshot DECIMAL(10,2) NOT NULL,
    subtotal            DECIMAL(10,2) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_app_addon (application_id, addon_id),
    CONSTRAINT fk_appaddon_app   FOREIGN KEY (application_id) REFERENCES applications (id),
    CONSTRAINT fk_appaddon_addon FOREIGN KEY (addon_id)       REFERENCES event_addons (id)
);

-- ==========================================
-- 4. PAYMENTS & CHECK-IN
-- ==========================================

CREATE TABLE payments (
    id                   CHAR(36)      NOT NULL DEFAULT (UUID()),
    application_id       CHAR(36)      NOT NULL,
    idempotency_key      VARCHAR(100)  NOT NULL,
    payment_type         ENUM('FULL','DEPOSIT','BALANCE') NOT NULL,
    amount               DECIMAL(10,2) NOT NULL,
    status               ENUM('PENDING','PAID','EXPIRED','FAILED') NOT NULL DEFAULT 'PENDING',
    promptpay_qr_payload TEXT,
    expires_at           DATETIME(6)   NOT NULL,
    paid_at              DATETIME(6),
    gateway_ref          VARCHAR(100),
    raw_webhook_payload  JSON,
    created_at           DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at           DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_payments_idem (idempotency_key),
    UNIQUE KEY uk_payments_gateway (gateway_ref),
    KEY idx_payments_application (application_id),
    KEY idx_payments_status (status),
    CONSTRAINT fk_payments_app FOREIGN KEY (application_id) REFERENCES applications (id)
);

CREATE TABLE booth_checkins (
    id              CHAR(36)    NOT NULL DEFAULT (UUID()),
    event_id        CHAR(36)    NOT NULL,
    application_id  CHAR(36)    NOT NULL,
    booth_id        CHAR(36)    NOT NULL,
    scanned_by      CHAR(36)    NOT NULL,
    scanned_at      DATETIME(6) NOT NULL,
    synced_at       DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    is_offline_sync BOOLEAN     NOT NULL DEFAULT FALSE,
    PRIMARY KEY (id),
    UNIQUE KEY uk_checkins_application (application_id),
    KEY idx_checkins_event (event_id),
    KEY idx_checkins_booth (booth_id),
    CONSTRAINT fk_checkin_event   FOREIGN KEY (event_id)       REFERENCES events (id),
    CONSTRAINT fk_checkin_app     FOREIGN KEY (application_id) REFERENCES applications (id),
    CONSTRAINT fk_checkin_booth   FOREIGN KEY (booth_id)       REFERENCES booths (id),
    CONSTRAINT fk_checkin_scanner FOREIGN KEY (scanned_by)     REFERENCES users (id)
);
