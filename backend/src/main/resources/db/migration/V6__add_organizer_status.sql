-- ผู้จัดงานต้องผ่านการอนุมัติก่อนใช้สิทธิ์ ORGANIZER: เก็บผลแยกจาก status (ACTIVE/SUSPENDED/BANNED)
-- NULL = ไม่ใช่ผู้จัดงาน
ALTER TABLE user_account
    ADD COLUMN organizer_status ENUM('PENDING','APPROVED','REJECTED') NULL AFTER status;

-- ผู้จัดงานที่มีอยู่แล้วถือว่าใช้งานได้ต่อ ยกเว้นคนที่ยังมีคำขอรอพิจารณาอยู่
UPDATE user_account SET organizer_status = 'APPROVED' WHERE role = 'ORGANIZER';
UPDATE user_account SET organizer_status = 'PENDING'
WHERE role = 'ORGANIZER'
  AND id IN (SELECT user_id FROM organizer_request WHERE status = 'PENDING');
