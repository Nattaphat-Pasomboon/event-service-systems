package com.event.backend.modules.audit.repository;

import com.event.backend.modules.admin.entity.AuditLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    /** บันทึกที่มีเป้าหมายเป็นรายการนี้ (เช่น บัญชีผู้ใช้) เรียงใหม่ไปเก่า และโหลดผู้ดำเนินการมาด้วย */
    @EntityGraph(attributePaths = "actor")
    List<AuditLog> findByTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc(String targetType, UUID targetId,
                                                                          Pageable pageable);
}
