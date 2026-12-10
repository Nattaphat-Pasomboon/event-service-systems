-- REQ-28 ข้อมูลร้านของผู้ค้า ชื่อผู้ติดต่อและเบอร์โทรใช้คอลัมน์ของ user_account (1 บัญชี = 1 ร้าน)
ALTER TABLE vendor_profile
    ADD COLUMN description      TEXT NULL,
    ADD COLUMN product_category VARCHAR(100) NULL;
