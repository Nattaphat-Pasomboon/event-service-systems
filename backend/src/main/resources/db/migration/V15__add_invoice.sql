-- สถานะจด VAT เป็นของตัวผู้จัดงาน ไม่ใช่ของงาน จึงแยกตารางโปรไฟล์ ไม่ใส่ที่ event
CREATE TABLE organizer_profile (
    user_id        CHAR(36)    NOT NULL,
    vat_registered BOOLEAN     NOT NULL DEFAULT FALSE,
    tax_id         VARCHAR(13) NULL,
    PRIMARY KEY (user_id),
    CONSTRAINT fk_organizer_profile_user FOREIGN KEY (user_id) REFERENCES user_account (id),
    CONSTRAINT chk_organizer_profile_vat CHECK (vat_registered = FALSE OR tax_id IS NOT NULL)
);

-- วิธีออกใบแจ้งหนี้เลือกต่องาน Event เดิมถือว่าออกเอง
ALTER TABLE event ADD COLUMN invoice_mode ENUM('AUTO', 'MANUAL') NOT NULL DEFAULT 'MANUAL';

-- allocated_at: โหมด B นับกำหนดออกใบแจ้งหนี้จากวันจัดสรรบูธ โหมด A นับจาก decided_at
-- invoice_reminded_at / invoice_warning_failed_at: เตือนผู้จัดงานที่ออกใบแจ้งหนี้ไม่ทัน
ALTER TABLE booking
    ADD COLUMN allocated_at              DATETIME(6) NULL,
    ADD COLUMN invoice_reminded_at       DATETIME(6) NULL,
    ADD COLUMN invoice_warning_failed_at DATETIME(6) NULL;

-- เลขที่ใบแจ้งหนี้ล่าสุดของแต่ละปี ใช้แถวนี้เป็นตัวล็อกให้เลขเรียงต่อเนื่องไม่ซ้ำ
CREATE TABLE invoice_sequence (
    seq_year    INT NOT NULL,
    last_number INT NOT NULL,
    PRIMARY KEY (seq_year)
);

-- ข้อมูลผู้ขายและยอดเก็บเป็นภาพ ณ วันที่ออก แก้โปรไฟล์หรือราคาโซนทีหลังต้องไม่เปลี่ยนใบแจ้งหนี้เดิม
CREATE TABLE invoice (
    id                   CHAR(36)      NOT NULL,
    number               VARCHAR(20)   NOT NULL,
    booking_id           CHAR(36)      NOT NULL,
    issued_by            ENUM('ORGANIZER', 'AUTO', 'OVERDUE') NOT NULL,
    issued_at            DATETIME(6)   NOT NULL,
    due_at               DATETIME(6)   NOT NULL,
    subtotal             DECIMAL(10,2) NOT NULL,
    vat_rate             DECIMAL(4,2)  NOT NULL,
    vat_amount           DECIMAL(10,2) NOT NULL,
    total                DECIMAL(10,2) NOT NULL,
    seller_vat_registered BOOLEAN      NOT NULL,
    seller_tax_id        VARCHAR(13)   NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_invoice_number (number),
    UNIQUE KEY uk_invoice_booking (booking_id),
    CONSTRAINT fk_invoice_booking FOREIGN KEY (booking_id) REFERENCES booking (id)
);
