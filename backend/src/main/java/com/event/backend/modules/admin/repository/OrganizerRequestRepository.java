package com.event.backend.modules.admin.repository;

import com.event.backend.modules.admin.entity.OrganizerRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface OrganizerRequestRepository extends JpaRepository<OrganizerRequest, UUID> {

    Page<OrganizerRequest> findByStatus(OrganizerRequest.Status status, Pageable pageable);
}
