package com.event.backend.modules.invoice.repository;

import com.event.backend.modules.invoice.entity.OrganizerProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface OrganizerProfileRepository extends JpaRepository<OrganizerProfile, UUID> {
}
