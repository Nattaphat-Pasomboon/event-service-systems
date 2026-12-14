package com.event.backend.modules.admin.repository;

import com.event.backend.modules.admin.entity.Appeal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AppealRepository extends JpaRepository<Appeal, UUID> {

    @EntityGraph(attributePaths = {"suspension", "suspension.user"})
    Page<Appeal> findByStatus(Appeal.Status status, Pageable pageable);

    @Query("select a.fileKey from AppealAttachment a")
    List<String> findAttachmentKey();

    boolean existsBySuspension_Id(UUID suspensionId);

    @EntityGraph(attributePaths = {"suspension", "attachmentList"})
    List<Appeal> findBySuspension_User_IdOrderByCreatedAtDesc(UUID userId);

    /** เลขท้ายสูงสุดของรหัส AP-xxxx ที่ใช้ไปแล้ว ยังไม่มีคำอุทธรณ์เลยได้ 0 */
    @Query(value = "select coalesce(max(cast(substring(code, 4) as unsigned)), 0) from appeal "
            + "where code like 'AP-%'", nativeQuery = true)
    long findLastCodeNumber();

    /** อ่านเฉพาะ id ของเจ้าของคำอุทธรณ์ เพื่อล็อกบัญชีก่อนโหลดข้อมูลจริง */
    @Query("select a.suspension.user.id from Appeal a where a.id = :id")
    Optional<UUID> findUserIdById(@Param("id") UUID id);
}
