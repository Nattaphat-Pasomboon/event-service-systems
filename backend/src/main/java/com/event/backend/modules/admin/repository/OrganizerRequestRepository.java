package com.event.backend.modules.admin.repository;

import com.event.backend.modules.admin.entity.OrganizerRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.Optional;
import java.util.UUID;

public interface OrganizerRequestRepository extends JpaRepository<OrganizerRequest, UUID> {

    Page<OrganizerRequest> findByStatus(OrganizerRequest.Status status, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from OrganizerRequest r where r.id = :id")
    Optional<OrganizerRequest> findByIdForUpdate(@Param("id") UUID id);
}
