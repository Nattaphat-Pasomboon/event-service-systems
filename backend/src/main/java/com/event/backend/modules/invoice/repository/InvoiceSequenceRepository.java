package com.event.backend.modules.invoice.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** ขอเลขถัดไปของปี ต้องเรียกใน transaction ของการออกใบแจ้งหนี้ ถ้า rollback เลขก็ไม่ถูกใช้ จึงไม่มีเลขข้าม */
@Repository
public class InvoiceSequenceRepository {

    @PersistenceContext
    private EntityManager entityManager;

    @Transactional(propagation = Propagation.MANDATORY)
    public int next(int year) {
        entityManager.createNativeQuery("INSERT INTO invoice_sequence (seq_year, last_number) VALUES (:year, 1) "
                        + "ON DUPLICATE KEY UPDATE last_number = last_number + 1")
                .setParameter("year", year).executeUpdate();
        // แถวนี้ถูกล็อกโดย upsert ข้างบนแล้ว FOR UPDATE ไม่ได้เพิ่มการกันซ้ำ แค่ให้ได้ค่าล่าสุดแน่นอนโดยไม่พึ่ง snapshot
        Number number = (Number) entityManager.createNativeQuery(
                        "SELECT last_number FROM invoice_sequence WHERE seq_year = :year FOR UPDATE")
                .setParameter("year", year).getSingleResult();
        return number.intValue();
    }
}
