package com.event.backend.modules.user.repository;

import com.event.backend.modules.user.entity.VendorProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface VendorProfileRepository extends JpaRepository<VendorProfile, UUID> {
}
