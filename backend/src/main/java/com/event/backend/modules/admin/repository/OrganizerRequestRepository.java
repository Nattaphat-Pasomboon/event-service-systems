package com.event.backend.modules.admin.repository;

import com.event.backend.modules.admin.entity.OrganizerRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrganizerRequestRepository extends JpaRepository<OrganizerRequest, UUID> {

    Page<OrganizerRequest> findByStatus(OrganizerRequest.Status status, Pageable pageable);

    /** สมัครใหม่คือคำขอใหม่ จึงมีได้หลายแถวต่อบัญชี */
    Optional<OrganizerRequest> findFirstByUser_IdOrderBySubmittedAtDescCodeDesc(UUID userId);

    boolean existsByUser_IdAndStatus(UUID userId, OrganizerRequest.Status status);

    /** เลขท้ายสูงสุดของรหัส ORG-xxxx ที่ใช้ไปแล้ว ยังไม่มีคำขอเลยได้ 0 */
    @Query(value = "select coalesce(max(cast(substring(code, 5) as unsigned)), 0) from organizer_request "
            + "where code like 'ORG-%'", nativeQuery = true)
    long findLastCodeNumber();

    @Query("select d.fileKey from OrganizerDocument d where d.organizerRequest.user.id = :userId")
    List<String> findDocumentKeyByUserId(@Param("userId") UUID userId);

    @Query("select d.fileKey from OrganizerDocument d")
    List<String> findDocumentKey();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from OrganizerRequest r where r.id = :id")
    Optional<OrganizerRequest> findByIdForUpdate(@Param("id") UUID id);
}
