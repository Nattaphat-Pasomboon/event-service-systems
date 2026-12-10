package com.event.backend.modules.user.repository;

import com.event.backend.modules.user.entity.VendorProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VendorProfileRepository extends JpaRepository<VendorProfile, UUID> {

    Optional<VendorProfile> findByUser_Id(UUID userId);

    @Query("select p.imageKey from VendorProfile p where p.user.id = :userId and p.imageKey is not null")
    List<String> findImageKeyByUserId(@Param("userId") UUID userId);

    @Query("select p.imageKey from VendorProfile p where p.imageKey is not null")
    List<String> findImageKey();

    List<VendorProfile> findByUser_IdIn(Collection<UUID> userId);
}
