-- REQ-43 (T6.1, T6.2): สลิปที่รอผู้จัดงานตรวจเกิน 1 วันทำการ เตือนผู้จัดงาน แล้วอีก 1 วันทำการแจ้ง Admin
-- เก็บเวลาที่แจ้งแล้วไว้ที่สลิป job รันซ้ำจึงไม่แจ้งซ้ำ
ALTER TABLE payment
    ADD COLUMN reviewer_reminded_at DATETIME(6) NULL,
    ADD COLUMN admin_notified_at    DATETIME(6) NULL;
