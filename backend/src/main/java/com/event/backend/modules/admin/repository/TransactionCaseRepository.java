package com.event.backend.modules.admin.repository;

import com.event.backend.modules.admin.entity.TransactionCase;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TransactionCaseRepository extends JpaRepository<TransactionCase, UUID> {

    @EntityGraph(attributePaths = {"organizer", "vendor"})
    @Query("""
            select c from TransactionCase c
            where (:status is null or c.status = :status)
              and c.createdAt >= :from and c.createdAt < :until
            """)
    Page<TransactionCase> search(@Param("status") TransactionCase.Status status,
                                 @Param("from") LocalDateTime from,
                                 @Param("until") LocalDateTime until,
                                 Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from TransactionCase c where c.id = :id")
    Optional<TransactionCase> findByIdForUpdate(@Param("id") UUID id);

    /** เคสรวมคำร้องเรียนที่ยังไม่ปิดของผู้จัดงาน (ไม่มี vendor) ล็อกแถวไว้ กันชนกับ Admin ที่กำลังตัดสิน */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from TransactionCase c where c.organizer.id = :organizerId and c.type = :type "
            + "and c.vendor is null and c.status <> :closed order by c.createdAt, c.id")
    List<TransactionCase> findOpenGroupCase(@Param("organizerId") UUID organizerId,
                                            @Param("type") TransactionCase.Type type,
                                            @Param("closed") TransactionCase.Status closed);

    /** เคสที่ไม่มี refundDueAt นับด้วย จะได้ไม่หายจากคิวเพราะข้อมูลขาด */
    @EntityGraph(attributePaths = {"organizer", "vendor"})
    @Query("""
            select c from TransactionCase c
            where c.type = :type and c.status <> :closed
              and (c.refundDueAt is null or c.refundDueAt < :now)
            """)
    Page<TransactionCase> searchOverdue(@Param("type") TransactionCase.Type type,
                                        @Param("closed") TransactionCase.Status closed,
                                        @Param("now") LocalDateTime now,
                                        Pageable pageable);
}
