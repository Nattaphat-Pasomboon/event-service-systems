-- REQ-16: รูปปกของ Event เก็บเป็น object key ใน MinIO เป็น NULL ได้เพราะ Draft อาจยังไม่ได้ใส่รูป
ALTER TABLE event
    ADD COLUMN image_key VARCHAR(255) NULL AFTER end_date;
