-- REQ-42: ผู้ค้าโอนเกินยอดใบแจ้งหนี้ ผู้จัดงานยืนยันยอดที่ถูกต้องแล้วคืนส่วนเกินเป็นรายการคืนเงินของมันเอง
-- การจองเดียวจึงมีรายการคืนเงินได้มากกว่า 1 รายการ (ส่วนเกิน และการคืนตอนยกเลิกหรือหมดอายุภายหลัง)
-- FK ต้องมี index ของ booking_id เสมอ จึงเพิ่ม index ธรรมดาก่อนถอด unique key
ALTER TABLE refund
    ADD KEY idx_refund_booking (booking_id);
ALTER TABLE refund
    DROP INDEX uk_refund_booking;
