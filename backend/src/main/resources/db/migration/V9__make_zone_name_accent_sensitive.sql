-- collation ปริยายไม่แยกวรรณยุกต์ ชื่อโซน "เสือ" กับ "เสื้อ" จึงชนกัน ยังคงไม่แยกตัวพิมพ์เล็กใหญ่
ALTER TABLE event_zone
    MODIFY name VARCHAR(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_as_ci NOT NULL;
