package com.event.backend.modules.admin.repository;

import com.event.backend.modules.admin.entity.Appeal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface AppealRepository extends JpaRepository<Appeal, UUID> {

    @EntityGraph(attributePaths = {"suspension", "suspension.user"})
    Page<Appeal> findByStatus(Appeal.Status status, Pageable pageable);

    /** อ่านเฉพาะ id ของเจ้าของคำอุทธรณ์ เพื่อล็อกบัญชีก่อนโหลดข้อมูลจริง */
    @Query("select a.suspension.user.id from Appeal a where a.id = :id")
    Optional<UUID> findUserIdById(@Param("id") UUID id);
}
