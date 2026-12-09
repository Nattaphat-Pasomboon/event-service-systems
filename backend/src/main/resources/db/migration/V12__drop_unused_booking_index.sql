-- index ที่ MySQL สร้างให้ foreign key เดิม ไม่ถูกลบตาม DROP FOREIGN KEY ใน V11
ALTER TABLE booking DROP KEY fk_booking_booth;
