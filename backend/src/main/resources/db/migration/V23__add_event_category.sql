-- REQ-29 หมวดของงาน ใช้กรองตอนค้นหา Event
ALTER TABLE event
    ADD COLUMN category VARCHAR(100) NULL;
