-- REQ-28 รูปโปรไฟล์ร้าน เก็บเป็นคีย์ใน object storage
ALTER TABLE vendor_profile
    ADD COLUMN image_key VARCHAR(255) NULL;
