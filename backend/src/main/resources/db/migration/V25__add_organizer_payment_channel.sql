-- REQ-32 ช่องทางรับเงินของผู้จัดงาน ผู้ค้าโอนตรง ระบบไม่รับเงินแทน
ALTER TABLE organizer_profile
    ADD COLUMN bank_name           VARCHAR(100) NULL,
    ADD COLUMN bank_account_name   VARCHAR(150) NULL,
    ADD COLUMN bank_account_number VARCHAR(15)  NULL,
    ADD COLUMN promptpay_id        VARCHAR(15)  NULL;
