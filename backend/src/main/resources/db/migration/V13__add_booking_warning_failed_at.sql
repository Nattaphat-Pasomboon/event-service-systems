-- เวลาที่ส่งคำเตือนพลาดครั้งแรก ใช้นับช่วงลองส่งใหม่
ALTER TABLE booking ADD COLUMN warning_failed_at DATETIME(6) NULL AFTER submitted_at;
