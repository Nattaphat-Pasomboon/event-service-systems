package com.event.backend.modules.audit.repository;

import com.event.backend.modules.admin.entity.AuditLog;
import com.event.backend.modules.user.entity.UserAccount;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** สืบทอด Repository เปล่าแทน JpaRepository เพื่อไม่ให้โค้ดมีวิธีลบ audit log */
public interface AuditLogRepository extends Repository<AuditLog, Long> {

    AuditLog save(AuditLog log);

    @EntityGraph(attributePaths = "actor")
    @Query("""
            select l from AuditLog l
            where l.actor.role = :role
              and (:actor is null or lower(l.actor.email) like :actor escape '!'
                   or lower(l.actor.displayName) like :actor escape '!')
              and (:action is null or l.action = :action)
              and l.createdAt >= :from and l.createdAt < :until
            """)
    Page<AuditLog> search(@Param("role") UserAccount.Role role, @Param("actor") String actor,
                          @Param("action") String action, @Param("from") LocalDateTime from,
                          @Param("until") LocalDateTime until, Pageable pageable);

    /** บันทึกที่มีเป้าหมายเป็นรายการนี้ (เช่น บัญชีผู้ใช้) เรียงใหม่ไปเก่า และโหลดผู้ดำเนินการมาด้วย */
    @EntityGraph(attributePaths = "actor")
    List<AuditLog> findByTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc(String targetType, UUID targetId,
                                                                          Pageable pageable);
}
