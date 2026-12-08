package com.event.backend.modules.admin.repository;

import com.event.backend.modules.admin.entity.AccountSuspension;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AccountSuspensionRepository extends JpaRepository<AccountSuspension, UUID> {

    @EntityGraph(attributePaths = {"suspendedBy", "liftedBy"})
    List<AccountSuspension> findByUser_IdOrderBySuspendedAtDesc(UUID userId);

    List<AccountSuspension> findByUser_IdAndLiftedAtIsNull(UUID userId);
}
